package me.one_org.melody.Lake;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.event.ListenerContainerIdleEvent;
import org.springframework.kafka.listener.ConsumerAwareRebalanceListener;
import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Metrics;
import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Aspects.NoLogging;
import me.oneorg.melody.events.Topics;

/**
 * activity.v1 ke saare events bucket me (data lake) - Postgres ko chhue bina. assets/docs/activity-lake-plan.md step 1.
 *
 * <p>Apna consumer group (melody-archive): activity.v1 ka akela consumer. Postgres me ginti ab Lake/HourlyAggregator
 * karta hai, har ghante isi bucket se. Events memory me jama hote hain; flush tab jab 5 minute ho jaayein, maxEvents ho jaayein, ghanta badle
 * ya partition chhin rahi ho. Flush = gzipped JSON Lines file bucket me, <b>phir</b> Kafka offset commit.
 * Upload fail = offset nahi badhta, consumer wapas pehle offset pe (seek) - kuch nahi khota, baad me dobara padhega.
 *
 * <p>Sab kuch consumer thread pe chalta hai (listener, idle event, rebalance) - isliye buffers ko lock nahi chahiye.
 */
@NoLogging
@Component
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnProperty(name = "melody.lake.archiver.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class LakeArchiver implements ConsumerAwareRebalanceListener {

    static final String LISTENER_ID = "lake-archive";
    static final int UPLOAD_ATTEMPTS = 3;

    private final LakeStore store;
    private final String prefix;
    private final Duration flushInterval;
    private final int maxEvents;
    private final Clock clock;
    private final Duration retryPause;
    private final Map<Integer, LakeBatch> batches = new HashMap<>();

    @Autowired
    public LakeArchiver(LakeStore store,
                        @Value("${melody.lake.prefix:lake/activity}") String prefix,
                        @Value("${melody.lake.flush-interval:PT5M}") Duration flushInterval,
                        @Value("${melody.lake.max-events:5000}") int maxEvents) {
        this(store, prefix, flushInterval, maxEvents, Clock.systemUTC(), Duration.ofSeconds(10));
    }

    LakeArchiver(LakeStore store, String prefix, Duration flushInterval, int maxEvents, Clock clock, Duration retryPause) {
        this.store = store;
        this.prefix = prefix.replaceAll("/+$", "");
        this.flushInterval = flushInterval;
        this.maxEvents = maxEvents;
        this.clock = clock;
        this.retryPause = retryPause;
    }

    /** Kafka ka batch: buffer me jodo; ghanta badle to pehle purana batch flush; phir dekho flush ka time hua kya. */
    @KafkaListener(id = LISTENER_ID, idIsGroup = false, topics = Topics.ACTIVITY, containerFactory = "lakeArchiveFactory")
    public void onBatch(List<ConsumerRecord<String, SpecificRecord>> records, Consumer<?, ?> consumer) {
        Instant now = clock.instant();
        Set<Integer> rewound = new HashSet<>();
        for (ConsumerRecord<String, SpecificRecord> r : records) {
            // Upload fail pe is partition ko seek kar diya: iske baaki records dobara aayenge, abhi chhodo
            if (rewound.contains(r.partition())) continue;
            Instant eventTime = LakeBatch.eventTime(r, now);
            LakeBatch batch = batches.get(r.partition());
            if (batch != null && !batch.sameHour(eventTime)) {
                if (!flush(batch, consumer, true)) {
                    rewound.add(r.partition());
                    continue;
                }
                batch = null;
            }
            if (batch == null) {
                batch = new LakeBatch(r.partition(), r.offset(), eventTime, now);
                batches.put(r.partition(), batch);
            }
            batch.add(r);
        }
        flushDue(consumer);
    }

    /** Traffic ruk gaya ho to bhi purana buffer 5 minute me bucket pahunch jaaye (idle event consumer thread pe aata hai). */
    @EventListener(condition = "event.listenerId.startsWith('" + LISTENER_ID + "')")
    public void onIdle(ListenerContainerIdleEvent event) {
        flushDue(event.getConsumer());
    }

    void flushDue(Consumer<?, ?> consumer) {
        Instant now = clock.instant();
        for (LakeBatch batch : List.copyOf(batches.values())) {
            boolean full = batch.records() >= maxEvents;
            boolean old = !batch.startedAt.plus(flushInterval).isAfter(now);
            if (full || old) flush(batch, consumer, true);
        }
    }

    /** Partition kisi aur ke paas ja rahi hai (ya shutdown): jo hai abhi bhej do, commit karke chhodo. */
    @Override
    public void onPartitionsRevokedBeforeCommit(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        for (TopicPartition tp : partitions) {
            LakeBatch batch = batches.get(tp.partition());
            if (batch != null) flush(batch, consumer, false);
        }
    }

    /** Partition chhin gayi (commit ho hi nahi sakta): buffer phenko, naya maalik committed offset se padhega. */
    @Override
    public void onPartitionsLost(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        partitions.forEach(tp -> batches.remove(tp.partition()));
    }

    /**
     * File upload (3 koshish), phir offset commit. Fail: buffer hatao, aur seekBack ho to consumer ko pehle offset pe
     * le jao taaki wahi events dobara aayen. @return upload hua ya nahi.
     */
    boolean flush(LakeBatch batch, Consumer<?, ?> consumer, boolean seekBack) {
        batches.remove(batch.partition);
        TopicPartition tp = new TopicPartition(Topics.ACTIVITY, batch.partition);
        String key = batch.key(prefix);
        byte[] body = batch.finish();
        if (batch.lines() > 0 && !upload(key, body)) {
            Metrics.counter("lake.flush.failures").increment();
            if (seekBack) consumer.seek(tp, batch.firstOffset);
            log.error("[LAKE] {} not archived after {} tries; Kafka offset stays at {} and it will be read again",
                    key, UPLOAD_ATTEMPTS, batch.firstOffset);
            return false;
        }
        consumer.commitSync(Map.of(tp, new OffsetAndMetadata(batch.lastOffset() + 1)));
        Metrics.counter("lake.archived.events").increment(batch.lines());
        if (batch.lines() > 0) log.info("[LAKE] {} events -> {} ({} KB)", batch.lines(), key, body.length / 1024);
        return true;
    }

    private boolean upload(String key, byte[] body) {
        for (int attempt = 1; attempt <= UPLOAD_ATTEMPTS; attempt++) {
            try {
                store.put(key, body);
                return true;
            } catch (RuntimeException e) {
                log.warn("[LAKE] upload {} failed (try {}/{}): {}", key, attempt, UPLOAD_ATTEMPTS, e.getMessage());
                if (attempt < UPLOAD_ATTEMPTS) pause();
            }
        }
        return false;
    }

    private void pause() {
        try {
            Thread.sleep(retryPause.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Test ke liye: kis partition ka buffer abhi khula hai. */
    boolean hasBatch(int partition) {
        return batches.containsKey(partition);
    }
}
