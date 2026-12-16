package me.one_org.melody.Events.Kafka;

import me.one_org.melody.Aspects.NoLogging;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yaml ki melody.events.* settings (core API ke saare events Kafka se jaate hain).
 * Koi value na di ho to neeche ke defaults lagte hain.
 */
@NoLogging
@ConfigurationProperties(prefix = "melody.events")
public record EventsProperties(
        String source,
        Duration produceTimeout,
        int maxConcurrentSends,
        int maxBatchSize,
        Duration maxClockSkew,
        int telemetryPerUserPerMinute,
        Duration otpFallbackAfter) {

    public EventsProperties {
        if (source == null || source.isBlank()) source = "core-api";
        if (produceTimeout == null) produceTimeout = Duration.ofSeconds(3); // Kafka ack ka max wait
        if (maxConcurrentSends <= 0) maxConcurrentSends = 64;              // bulkhead ki limit
        if (maxBatchSize <= 0) maxBatchSize = 50;                          // ek batch me max events
        if (maxClockSkew == null) maxClockSkew = Duration.ofHours(24);     // phone ki ghadi kitni galat chal sakti hai
        if (telemetryPerUserPerMinute <= 0) telemetryPerUserPerMinute = 300; // rate limit
        if (otpFallbackAfter == null) otpFallbackAfter = Duration.ofSeconds(30); // ab use nahi hota (Redis fallback hata diya); record ka shape same rakha hai
    }
}
