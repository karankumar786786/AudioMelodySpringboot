package me.one_org.melody.Lake;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import me.oneorg.melody.events.Topics;

/**
 * Pehli baar watermark kahan se shuru ho. Purana ActivityConsumer (group melody-activity) jahan tak Postgres me
 * jod chuka tha, uske baad se hi hourly job ginta hai - warna lake ke pichhle ~3 din dobara gin jaate.
 *
 * <p>Interface taaki test bina Kafka ke chale.
 */
public interface WatermarkSeed {

    /** Purana group jo ab ActivityConsumer ke saath hata diya. */
    String OLD_GROUP = "melody-activity";

    /**
     * partition -> aakhri offset jo already gina ja chuka (khaali = kuch nahi gina, sab gino).
     * Purana consumer abhi bhi chal raha ho to exception: abhi seed karna double count karega.
     */
    Map<Integer, Long> countedUpTo();

    /** Kafka AdminClient se melody-activity ke committed offsets. */
    @Component
    class FromKafka implements WatermarkSeed {

        private final KafkaAdmin kafkaAdmin;

        public FromKafka(KafkaAdmin kafkaAdmin) {
            this.kafkaAdmin = kafkaAdmin;
        }

        @Override
        public Map<Integer, Long> countedUpTo() {
            Map<String, Object> props = new HashMap<>(kafkaAdmin.getConfigurationProperties());
            props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 10_000);
            props.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 10_000);
            try (AdminClient admin = AdminClient.create(props)) {
                var group = admin.describeConsumerGroups(List.of(OLD_GROUP)).all().get(10, TimeUnit.SECONDS).get(OLD_GROUP);
                if (group != null && !group.members().isEmpty()) {
                    // Deploy ke beech purana core abhi bhi plays likh raha hai - agli baar try karo
                    throw new IllegalStateException(OLD_GROUP + " still has " + group.members().size()
                            + " active member(s); waiting for the old ActivityConsumer to stop");
                }
                Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(OLD_GROUP)
                        .partitionsToOffsetAndMetadata().get(10, TimeUnit.SECONDS);
                Map<Integer, Long> out = new HashMap<>();
                committed.forEach((tp, om) -> {
                    // committed = agla padhne wala offset, to gina hua aakhri = committed - 1
                    if (om != null && Topics.ACTIVITY.equals(tp.topic())) out.put(tp.partition(), om.offset() - 1);
                });
                return out;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while reading " + OLD_GROUP + " offsets", e);
            } catch (IllegalStateException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("Cannot read " + OLD_GROUP + " offsets: " + e.getMessage(), e);
            }
        }
    }
}
