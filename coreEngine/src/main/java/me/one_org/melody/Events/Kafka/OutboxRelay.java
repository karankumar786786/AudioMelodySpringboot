package me.one_org.melody.Events.Kafka;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Aspects.NoLogging;
import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.EventMeta;
import me.oneorg.melody.events.OutboxPayloads;
import me.oneorg.melody.events.Topics;
import tools.jackson.databind.json.JsonMapper;

/**
 * Outbox relay: outbox_events ki pending rows ko Kafka pe publish karta hai (pehle streams/ me tha).
 *
 * <p>Kab chalta hai: {@link OutboxWakeup.Signal} aane pe (koi row commit hui), app start ke 5 second baad,
 * aur ek dheeme safety timer pe (default har 6 ghante) - DB ko baar baar check nahi karta.
 * Sweep background thread pe chalta hai, request thread pe nahi.
 *
 * <p>Har batch: rows ko FOR UPDATE SKIP LOCKED se lock karo (do relay same row na uthayein), Avro banao,
 * asli topic ({@link Topics#physical}) pe bhejo with event-type header, Kafka ack ka wait, phir usi
 * transaction me "sent" mark. Ack aur commit ke beech crash ho to batch dobara jaata hai; consumers
 * event_id (= row id) se duplicate hata dete hain. Jo row Avro me na bane use 5 baar try, phir DLQ.
 * Retired event types (catalog.song, user.lifecycle) publish nahi hote - "dropped" mark ho jaate hain.
 *
 * <p>OUTBOX_RELAY_ENABLED=false se band (dev aur prod ek hi Aiven share karein to ek hi relay chale).
 */
@NoLogging
@Component
@ConditionalOnProperty(name = "melody.outbox-relay.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class OutboxRelay {

    static final int BATCH = 200;
    static final int MAX_ATTEMPTS = 5;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final KafkaTemplate<String, SpecificRecord> avro;
    private final KafkaTemplate<byte[], byte[]> dlq;
    private final JsonMapper json = JsonMapper.builder().build();
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean again = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "outbox-relay");
        t.setDaemon(true);
        return t;
    });
    private volatile Instant lastCleanup = Instant.EPOCH;

    public OutboxRelay(JdbcTemplate jdbc, TransactionTemplate tx, KafkaTemplate<String, SpecificRecord> avroKafkaTemplate,
                       KafkaTemplate<byte[], byte[]> dlqKafkaTemplate) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.avro = avroKafkaTemplate;
        this.dlq = dlqKafkaTemplate;
    }

    record Row(UUID id, String topic, String key, String payload, String source, Instant createdAt, int attempts) {}

    /** Koi outbox row commit hui -> background me sweep. */
    @EventListener
    public void onWakeup(OutboxWakeup.Signal signal) {
        worker.execute(this::sweep);
    }

    /** Safety timer: start ke 5 second baad, phir har 6 ghante (khoye hue wake-ups / restart ke liye). */
    @Scheduled(initialDelayString = "PT5S", fixedDelayString = "${melody.outbox-relay.safety-sweep:PT6H}")
    public void safetySweep() {
        sweep();
    }

    /** Jo bhi pending hai sab publish karo. Ek saath kai calls aayein to bas ek extra round chalta hai. */
    public int sweep() {
        if (!running.compareAndSet(false, true)) {
            again.set(true);
            return 0;
        }
        int total = 0;
        try {
            do {
                again.set(false);
                int n;
                do {
                    Integer published = tx.execute(status -> publishBatch());
                    n = published == null ? 0 : published;
                    total += n;
                } while (n == BATCH);
            } while (again.get());
            cleanupIfDue();
        } catch (Exception e) {
            log.warn("Outbox sweep stopped: {} (rows stay pending and are retried on the next wake-up)", e.getMessage());
        } finally {
            running.set(false);
        }
        if (total > 0) log.info("Outbox relay handled {} rows", total);
        return total;
    }

    int publishBatch() {
        List<Row> rows = jdbc.query("""
                SELECT id, topic, msg_key, payload::text, source, created_at, attempts
                  FROM outbox_events
                 WHERE sent_at IS NULL
                 ORDER BY created_at
                 LIMIT ?
                 FOR UPDATE SKIP LOCKED
                """, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getInt(7)), BATCH);
        if (rows.isEmpty()) return 0;

        List<CompletableFuture<?>> acks = new ArrayList<>();
        List<Row> published = new ArrayList<>();
        List<Row> dropped = new ArrayList<>();
        for (Row row : rows) {
            if (!Topics.isPublished(row.topic())) {
                dropped.add(row);
                continue;
            }
            SpecificRecord value;
            try {
                value = convert(row);
            } catch (Exception e) {
                failed(row, e);
                continue;
            }
            ProducerRecord<String, SpecificRecord> record = new ProducerRecord<>(
                    Topics.physical(row.topic()), null, row.createdAt().toEpochMilli(), row.key(), value);
            record.headers().add(Topics.EVENT_TYPE_HEADER, row.topic().getBytes(StandardCharsets.UTF_8));
            acks.add(avro.send(record));
            published.add(row);
        }
        avro.flush();
        try {
            CompletableFuture.allOf(acks.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            // Rollback: kuch bhi sent mark nahi hua; poora batch agli baar dobara.
            throw new IllegalStateException("Kafka did not acknowledge the outbox batch", e);
        }
        markSent(published);
        markDropped(dropped);
        return rows.size();
    }

    @SuppressWarnings("unchecked")
    SpecificRecord convert(Row row) {
        Map<String, Object> payload = json.readValue(row.payload(), Map.class);
        EventMeta meta = EventIds.meta(row.id().toString(), row.createdAt(), row.createdAt(), row.source());
        return OutboxPayloads.toAvro(row.topic(), payload, meta);
    }

    /** Rows ko sent mark karo. Email rows ka payload khaali (OTP DB me na pada rahe). */
    private void markSent(List<Row> rows) {
        if (rows.isEmpty()) return;
        jdbc.batchUpdate("""
                UPDATE outbox_events
                   SET sent_at = now(), attempts = attempts + 1, last_error = NULL,
                       payload = CASE WHEN topic LIKE 'notification.email%' THEN '{}'::jsonb ELSE payload END
                 WHERE id = ?
                """, rows, rows.size(), (ps, r) -> ps.setObject(1, r.id()));
    }

    /** Retired event types: publish nahi, bas band karo taaki queue na atke. */
    private void markDropped(List<Row> rows) {
        if (rows.isEmpty()) return;
        jdbc.batchUpdate("UPDATE outbox_events SET sent_at = now(), last_error = 'dropped: event type retired' WHERE id = ?",
                rows, rows.size(), (ps, r) -> ps.setObject(1, r.id()));
        log.info("Outbox relay dropped {} rows of retired event types", rows.size());
    }

    /** Row fail hui: attempts +1 aur error. 5 attempts ke baad DLQ (email ho to body chhupa ke) aur sent mark. */
    private void failed(Row row, Exception e) {
        String error = String.valueOf(e.getMessage());
        if (error.length() > 450) error = error.substring(0, 450);
        int attempts = row.attempts() + 1;
        if (attempts >= MAX_ATTEMPTS) {
            boolean sensitive = row.topic().startsWith("notification.email");
            ProducerRecord<byte[], byte[]> record = new ProducerRecord<>(Topics.DLQ,
                    row.key() == null ? null : row.key().getBytes(StandardCharsets.UTF_8),
                    (sensitive ? "{\"redacted\":true}" : row.payload()).getBytes(StandardCharsets.UTF_8));
            record.headers().add("source-topic", row.topic().getBytes(StandardCharsets.UTF_8));
            record.headers().add("outbox-id", row.id().toString().getBytes(StandardCharsets.UTF_8));
            record.headers().add("error", error.getBytes(StandardCharsets.UTF_8));
            dlq.send(record);
            jdbc.update("UPDATE outbox_events SET sent_at = now(), attempts = ?, last_error = ? WHERE id = ?",
                    attempts, "dead-lettered: " + error, row.id());
            log.error("Outbox row {} ({}) dead-lettered after {} attempts: {}", row.id(), row.topic(), attempts, error);
        } else {
            jdbc.update("UPDATE outbox_events SET attempts = ?, last_error = ? WHERE id = ?", attempts, error, row.id());
            log.warn("Outbox row {} ({}) could not be converted (attempt {}): {}", row.id(), row.topic(), attempts, error);
        }
    }

    /** 3 din se purani published rows hatao - ghante me max ek baar. */
    private void cleanupIfDue() {
        if (Instant.now().isBefore(lastCleanup.plusSeconds(3600))) return;
        lastCleanup = Instant.now();
        int deleted = jdbc.update("DELETE FROM outbox_events WHERE sent_at IS NOT NULL AND sent_at < ?",
                Timestamp.from(Instant.now().minusSeconds(3 * 24 * 3600)));
        if (deleted > 0) log.info("Outbox cleanup removed {} published rows", deleted);
    }

    /** App band hote waqt background thread rok do. */
    @PreDestroy
    void shutdown() {
        worker.shutdownNow();
    }
}
