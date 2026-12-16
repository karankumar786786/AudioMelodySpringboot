package me.one_org.melody.Services.Authentication;

import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Exceptions.TooManyRequestsException;

/**
 * Rate limit (login, OTP jaise endpoints) - isi server ki memory me Bucket4j baaltiyan (pehle Redis counters the;
 * ab Redis sirf cache hai). coreEngine ek instance hai, to memory kaafi hai; restart pe ginti zero ho jaati hai.
 * Har key ki baalti: window me maxRequests token, window ke hisaab se poori bharti hai.
 */
@Service
@Slf4j
public class RateLimiterService {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1)).maximumSize(200_000).build();
    private final Cache<String, Instant> cooldowns = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1)).maximumSize(200_000).build();

    /** Is key pe window me maxRequests se zyada hue to 429. */
    public void checkRateLimit(String key, int maxRequests, Duration window) {
        Bucket bucket = buckets.get(key + "|" + maxRequests + "|" + window.toMillis(), k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(maxRequests).refillIntervally(maxRequests, window).build())
                .build());
        if (!bucket.tryConsume(1)) {
            log.warn("Rate limit exceeded for key [{}]: {} in {}", key, maxRequests, window);
            throw new TooManyRequestsException("Too many requests. Please try again later.");
        }
    }

    /** Cooldown chal raha hai to 429 ("X seconds wait karo"). */
    public void checkCooldown(String key) {
        Instant until = cooldowns.getIfPresent(key);
        if (until == null) return;
        long secondsLeft = Duration.between(Instant.now(), until).toSeconds();
        if (secondsLeft <= 0) {
            cooldowns.invalidate(key);
            return;
        }
        throw new TooManyRequestsException("Please wait " + secondsLeft + " seconds before requesting another code.");
    }

    /** Cooldown shuru karo (jaise OTP resend ke baad 60 second). */
    public void setCooldown(String key, Duration duration) {
        cooldowns.put(key, Instant.now().plus(duration));
    }
}
