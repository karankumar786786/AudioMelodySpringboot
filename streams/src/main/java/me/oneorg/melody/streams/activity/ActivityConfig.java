package me.oneorg.melody.streams.activity;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;

import me.oneorg.melody.streams.config.KafkaPipelineConfig;

@Configuration
@Profile("activity")
/**
 * activity profile ki setting: user_history sink ka listener.
 */
public class ActivityConfig {

    /** History sink ka listener. */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, Object> historySinkFactory(
            KafkaPipelineConfig config, DeadLetterPublishingRecoverer recoverer) {
        return config.batchFactory("melody-history-sink", true, 2000, recoverer);
    }
}
