package me.one_org.melody.Lake;

import java.util.Collection;
import java.util.Map;

import org.apache.kafka.clients.consumer.Consumer;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.listener.ConsumerAwareRebalanceListener;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties.AckMode;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Events.Kafka.KafkaConsumersConfig;

/**
 * LakeArchiver ka listener factory. Offset commit hum khud karte hain (AckMode.MANUAL + commitSync), sirf
 * upload ke baad - Spring apne aap commit nahi karta. Idle event har 30 second, taaki chup traffic me bhi flush ho.
 */
@Configuration
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnProperty(name = "melody.lake.archiver.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class LakeArchiverConfig {

    static final String GROUP_ID = "melody-archive";

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, Object> lakeArchiveFactory(
            KafkaConsumersConfig config, ObjectProvider<LakeArchiver> archiver) {
        Map<String, Object> props = config.consumerProps(GROUP_ID);
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 500);
        props.put(ConsumerConfig.FETCH_MIN_BYTES_CONFIG, 64 * 1024);
        props.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG, 5000);
        ConcurrentKafkaListenerContainerFactory<String, Object> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(props));
        factory.setBatchListener(true);
        factory.getContainerProperties().setAckMode(AckMode.MANUAL);
        factory.getContainerProperties().setIdleEventInterval(30_000L);
        // Archiver seedha inject nahi karte: @KafkaListener process karte waqt Spring ye factory maangta hai
        // jab LakeArchiver abhi ban hi raha hota hai -> circular dependency, core start nahi hota.
        // Isliye rebalance ke waqt (startup ke kaafi baad) provider se archiver lete hain.
        factory.getContainerProperties().setConsumerRebalanceListener(new ConsumerAwareRebalanceListener() {
            @Override
            public void onPartitionsRevokedBeforeCommit(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
                archiver.getObject().onPartitionsRevokedBeforeCommit(consumer, partitions);
            }

            @Override
            public void onPartitionsLost(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
                archiver.getObject().onPartitionsLost(consumer, partitions);
            }
        });
        // Listener khud fail nahi hota (upload fail pe seek karta hai); koi anokhi exception aaye to 2 baar
        // dobara, phir sirf log. Error handler commit na kare - commit sirf upload ke baad archiver karta hai.
        DefaultErrorHandler errors = new DefaultErrorHandler(
                (record, ex) -> log.error("[LAKE] skipped record {}-{}@{}: {}",
                        record.topic(), record.partition(), record.offset(), ex.getMessage()),
                new FixedBackOff(5000L, 2));
        errors.setAckAfterHandle(false);
        factory.setCommonErrorHandler(errors);
        return factory;
    }
}
