package me.one_org.melody.Services.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Enums.PurposeEnum;
import me.one_org.melody.Exceptions.TooManyRequestsException;
import me.one_org.melody.Services.Authentication.UserSessionStore.UserSession;
import me.one_org.melody.Services.General.StateKv;
import me.one_org.melody.Support.TestValkey;

/** Asli Valkey: OTP (sirf hash), token blacklist, rotated refresh tokens, user sessions - sab TTL ke saath; aur memory wala rate limiter. */
@Testcontainers(disabledWithoutDocker = true)
class AuthStateStoresIT {

    StringRedisTemplate redis;
    StateKv kv;

    @BeforeEach
    void setUp() {
        redis = TestValkey.template();
        TestValkey.flush();
        kv = TestValkey.kv();
    }

    @Test
    void otpIsStoredHashedWithTtl() {
        OtpStore otps = new OtpStore(kv);
        otps.set("a@x.com", new OtpDataDto("123456", "tmp", "a@x.com", "A", PurposeEnum.REGISTER, 0), Duration.ofMinutes(10));
        String raw = redis.opsForValue().get("state:otp:user:a@x.com");
        assertThat(raw).doesNotContain("123456").contains(OtpStore.hash("123456"));
        assertThat(redis.getExpire("state:otp:user:a@x.com")).isBetween(590L, 600L);

        OtpDataDto stored = otps.get("a@x.com").orElseThrow();
        assertThat(OtpStore.matches(stored.otp(), "123456")).isTrue();
        assertThat(OtpStore.matches(stored.otp(), "000000")).isFalse();
        assertThat(stored.Purpose()).isEqualTo(PurposeEnum.REGISTER);
        assertThat(stored.userName()).isEqualTo("A");

        otps.setAttempts("a@x.com", 3);
        assertThat(otps.get("a@x.com").orElseThrow().attempts()).isEqualTo(3);
        // Galat try se TTL wapas 10 min nahi hota
        assertThat(redis.getExpire("state:otp:user:a@x.com")).isLessThanOrEqualTo(600L).isPositive();

        otps.delete("a@x.com");
        assertThat(otps.get("a@x.com")).isEmpty();
    }

    @Test
    void blacklistAndRotatedTokens() {
        TokenBlacklistService blacklist = new TokenBlacklistService(kv);
        blacklist.blacklistToken("jti-1", Duration.ofMinutes(5));
        assertThat(blacklist.isBlacklisted("jti-1")).isTrue();
        assertThat(new TokenBlacklistService(TestValkey.kv()).isBlacklisted("jti-1")).isTrue();
        assertThat(blacklist.isBlacklisted("jti-2")).isFalse();
        assertThat(redis.getExpire("state:revoked:jti-1")).isBetween(290L, 300L);
        blacklist.blacklistToken("jti-0", Duration.ZERO);
        assertThat(blacklist.isBlacklisted("jti-0")).isFalse();

        RotatedTokenStore rotated = new RotatedTokenStore(kv);
        rotated.record("old-refresh", "sess-1", Duration.ofDays(7));
        assertThat(rotated.inGrace("old-refresh", "sess-1")).isTrue();
        assertThat(rotated.inGrace("old-refresh", "sess-2")).isFalse();
        assertThat(redis.hasKey("state:rotated:old-refresh")).isFalse();
        rotated.remove("old-refresh");
        assertThat(rotated.inGrace("old-refresh", "sess-1")).isFalse();

        rotated.recordHash(OtpStore.hash("other"), "sess-1", Duration.ofDays(7));
        assertThat(rotated.inGrace("other", "sess-1")).isTrue();
    }

    private static UserSession session(String id, String user, String device, String token, LocalDateTime updated) {
        return new UserSession(id, user, device, OtpStore.hash(token), "Phone", "1.2.3.4", "Delhi",
                updated, LocalDateTime.now().plusDays(7), updated, updated);
    }

    @Test
    void userSessionsAreIndexedByDeviceAndTokenHash() {
        UserSessionStore store = new UserSessionStore(kv);
        LocalDateTime now = LocalDateTime.now();
        store.save(session("s1", "u1", "d1", "rt-1", now.minusHours(1)));
        store.save(session("s2", "u1", "d2", "rt-2", now));
        store.save(session("s3", "u2", "d1", "rt-3", now));

        assertThat(store.list("u1")).extracting(UserSession::id).containsExactly("s2", "s1");
        assertThat(store.count("u2")).isEqualTo(1);
        assertThat(store.find("u1", "d1").orElseThrow().holds("rt-1")).isTrue();
        assertThat(store.find("u1", "d1").orElseThrow().holds("rt-2")).isFalse();
        assertThat(redis.keys("state:*")).noneMatch(k -> k.contains("rt-"));
        assertThat(redis.getExpire("state:sess:u1:d1")).isGreaterThan(Duration.ofDays(6).toSeconds());

        // Rotation: purane token ka index hat jaata hai
        store.save(session("s1", "u1", "d1", "rt-1b", now));
        assertThat(store.findByRefreshToken("rt-1")).isEmpty();
        assertThat(store.findByRefreshToken("rt-1b").orElseThrow().id()).isEqualTo("s1");

        assertThat(store.deleteById("u1", "nope")).isZero();
        assertThat(store.deleteById("u1", "s2")).isEqualTo(1);
        assertThat(store.list("u1")).extracting(UserSession::id).containsExactly("s1");

        store.save(session("s4", "u1", "d4", "rt-4", now));
        assertThat(store.deleteOthers("u1", "d4")).isEqualTo(1);
        assertThat(store.list("u1")).extracting(UserSession::deviceId).containsExactly("d4");

        assertThat(store.deleteAll("u1")).isEqualTo(1);
        assertThat(store.list("u1")).isEmpty();
        assertThat(store.findByRefreshToken("rt-4")).isEmpty();
        assertThat(store.list("u2")).hasSize(1);

        // Expire hua session set me bacha ho to list padhte waqt saaf
        redis.delete("state:sess:u2:d1");
        assertThat(store.list("u2")).isEmpty();
        assertThat(redis.opsForSet().size("state:user:sessions:u2")).isZero();
    }

    @Test
    void rateLimitAndCooldownInMemory() {
        RateLimiterService limiter = new RateLimiterService();
        for (int i = 0; i < 3; i++) limiter.checkRateLimit("k", 3, Duration.ofMinutes(1));
        assertThatThrownBy(() -> limiter.checkRateLimit("k", 3, Duration.ofMinutes(1))).isInstanceOf(TooManyRequestsException.class);
        limiter.checkRateLimit("other", 3, Duration.ofMinutes(1));

        limiter.checkCooldown("c");
        limiter.setCooldown("c", Duration.ofSeconds(60));
        assertThatThrownBy(() -> limiter.checkCooldown("c")).isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("seconds");
    }
}
