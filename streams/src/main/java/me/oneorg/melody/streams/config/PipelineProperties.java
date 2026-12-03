package me.oneorg.melody.streams.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** melody.streams.* settings - saari stream services ke liye common. */
@ConfigurationProperties(prefix = "melody.streams")
public record PipelineProperties(
        String schemaRegistryUrl,
        String stateDir,
        int replicationFactor,
        /** Artist naya gaana laaye to followers ko email bhejo. */
        boolean newReleaseEmailsEnabled,
        Duration outboxSafetySweep) {

    public PipelineProperties {
        if (schemaRegistryUrl == null || schemaRegistryUrl.isBlank()) schemaRegistryUrl = "http://localhost:18081";
        if (stateDir == null || stateDir.isBlank()) stateDir = "/tmp/kafka-streams";
        if (replicationFactor <= 0) replicationFactor = 1;
        if (outboxSafetySweep == null) outboxSafetySweep = Duration.ofHours(6);
    }
}
