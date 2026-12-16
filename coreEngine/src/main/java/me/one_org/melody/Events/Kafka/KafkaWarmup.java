package me.one_org.melody.Events.Kafka;

import java.util.List;

import org.apache.avro.specific.SpecificRecord;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Aspects.NoLogging;
import me.oneorg.melody.events.Topics;

/**
 * App start hote hi background me Kafka se connection khol leta hai aur topics ki info le leta hai,
 * taaki pehli telemetry request ko connection banne ka wait na karna pade ("warm up").
 */
@NoLogging
@Component
@Slf4j
public class KafkaWarmup {

    private final KafkaTemplate<String, SpecificRecord> avro;

    public KafkaWarmup(KafkaTemplate<String, SpecificRecord> avroKafkaTemplate) {
        this.avro = avroKafkaTemplate;
    }

    /**
     * App poora ready hone ke baad ek virtual thread pe chalta hai (startup ko rokta nahi).
     * Kafka na mile to sirf warning - pehle send pe dobara try hoga.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        Thread.ofVirtual().name("kafka-warmup").start(() -> {
            try {
                for (String topic : List.of(Topics.ACTIVITY, Topics.EMAIL)) {
                    avro.partitionsFor(topic);
                }
                log.info("Kafka producers ready");
            } catch (Exception e) {
                log.warn("Kafka not reachable at start-up ({}); events retry on first use", e.getMessage());
            }
        });
    }
}
