package me.one_org.melody.Services.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Enums.PurposeEnum;
import me.one_org.melody.Exceptions.TooManyRequestsException;

/** Asli Postgres: OTP (sirf hash), token blacklist, rotated refresh tokens, cleanup; aur memory wala rate limiter. */
@Testcontainers(disabledWithoutDocker = true)
class AuthStateStoresIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        client = JdbcClient.create(ds);
    }

    @Test
    void otpIsStoredHashedAndExpires() {
        OtpStore otps = new OtpStore(client);
        otps.set("a@x.com", new OtpDataDto("123456", "tmp", "a@x.com", "A", PurposeEnum.REGISTER, 0), Duration.ofMinutes(10));
        assertThat(jdbc.queryForObject("SELECT otp_hash FROM user_otps WHERE email = 'a@x.com'", String.class))
                .isNotEqualTo("123456").hasSize(64);
        OtpDataDto stored = otps.get("a@x.com").orElseThrow();
        assertThat(OtpStore.matches(stored.otp(), "123456")).isTrue();
        assertThat(OtpStore.matches(stored.otp(), "000000")).isFalse();
        assertThat(stored.Purpose()).isEqualTo(PurposeEnum.REGISTER);
        otps.setAttempts("a@x.com", 3);
        assertThat(otps.get("a@x.com").orElseThrow().attempts()).isEqualTo(3);

        jdbc.update("UPDATE user_otps SET expires_at = now() - interval '1 minute'");
        assertThat(otps.get("a@x.com")).isEmpty();
        new AuthStateCleanup(client).cleanup();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_otps", Long.class)).isZero();
    }

    @Test
    void blacklistAndRotatedTokens() {
        TokenBlacklistService blacklist = new TokenBlacklistService(client);
        blacklist.blacklistToken("jti-1", Duration.ofMinutes(5));
        assertThat(blacklist.isBlacklisted("jti-1")).isTrue();
        // Naya instance (jaise restart / doosra server) bhi DB se dekhta hai
        assertThat(new TokenBlacklistService(client).isBlacklisted("jti-1")).isTrue();
        assertThat(blacklist.isBlacklisted("jti-2")).isFalse();

        RotatedTokenStore rotated = new RotatedTokenStore(client);
        rotated.record("old-refresh", "sess-1", Duration.ofDays(7));
        assertThat(rotated.inGrace("old-refresh", "sess-1")).isTrue();
        assertThat(rotated.inGrace("old-refresh", "sess-2")).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rotated_refresh_tokens WHERE token_hash = 'old-refresh'", Long.class)).isZero();
        rotated.remove("old-refresh");
        assertThat(rotated.inGrace("old-refresh", "sess-1")).isFalse();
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
