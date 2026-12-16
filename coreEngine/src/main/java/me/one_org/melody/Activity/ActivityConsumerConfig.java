package me.one_org.melody.Activity;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;

import me.one_org.melody.Events.Kafka.KafkaConsumersConfig;

/** activity.v1 ka batch listener: har poll 5 second tak wait, taaki Recombee/Algolia ko ek call me batch jaaye. */
@Configuration
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
public class ActivityConsumerConfig {

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, Object> activityFactory(
            KafkaConsumersConfig config, DeadLetterPublishingRecoverer recoverer) {
        return config.batchFactory("melody-activity", 5000, recoverer);
    }
}
