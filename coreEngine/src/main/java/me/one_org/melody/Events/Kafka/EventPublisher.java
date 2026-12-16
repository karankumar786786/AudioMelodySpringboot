package me.one_org.melody.Events.Kafka;

import java.nio.charset.StandardCharsets;
import me.oneorg.melody.events.Topics;

import me.one_org.melody.Aspects.NoLogging;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;

/**
 * Kafka pe Avro events bhejta hai.
 *
 * Avro = ek compact binary format jiska schema (kaunse fields) Schema Registry me rakha hota hai.
 * Bulkhead = ek limit ki ek saath kitne sends chal rahe ho sakte hain. Agar Kafka slow/down ho,
 * to requests ki line lag ke playback/login wale threads ko block na karein, isliye limit cross
 * hone pe turant mana kar dete hain.
 */
@NoLogging
@Component
public class EventPublisher {

    private final KafkaTemplate<String, SpecificRecord> kafkaTemplate;
    private final EventsProperties properties;
    private final Bulkhead bulkhead;

    public EventPublisher(KafkaTemplate<String, SpecificRecord> avroKafkaTemplate, EventsProperties properties) {
        this.kafkaTemplate = avroKafkaTemplate;
        this.properties = properties;
        this.bulkhead = Bulkhead.of("kafka-events", BulkheadConfig.custom()
                .maxConcurrentCalls(properties.maxConcurrentSends())
                .maxWaitDuration(java.time.Duration.ZERO)
                .build());
    }

    /**
     * Ek event bhejta hai aur Kafka ke "mil gaya" (ack) ka wait karta hai. Fail ya timeout pe
     * EventsUnavailableException (503), taaki app event rakh ke baad me dobara bheje.
     * occurredAt Kafka record ka timestamp banta hai (event kab hua tha).
     */
    public void publish(String topic, String key, SpecificRecord value, Instant occurredAt) {
        if (!bulkhead.tryAcquirePermission()) {
            throw new EventsUnavailableException("Event pipeline is busy, retry shortly", null);
        }

        CompletableFuture<?> future;
        try {
            // topic yahan logical event naam hai; asli topic Topics.physical() se, naam header me
            ProducerRecord<String, SpecificRecord> record =
                    new ProducerRecord<>(Topics.physical(topic), null, occurredAt.toEpochMilli(), key, value);
            record.headers().add(Topics.EVENT_TYPE_HEADER, topic.getBytes(StandardCharsets.UTF_8));
            // Send khatam (success ya fail) hote hi bulkhead ki jagah khaali karo
            future = kafkaTemplate.send(record).whenComplete((r, e) -> bulkhead.onComplete());
        } catch (Exception e) {
            bulkhead.onComplete();
            throw new EventsUnavailableException("Event pipeline unavailable", e);
        }

        try {
            future.get(properties.produceTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EventsUnavailableException("Interrupted while sending event", e);
        } catch (Exception e) {
            throw new EventsUnavailableException("Event pipeline unavailable", e);
        }
    }
}
