package me.one_org.melody.Services.Authentication;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import lombok.extern.slf4j.Slf4j;

/**
 * Logout kiye access tokens ki blacklist (table revoked_tokens, V22 - pehle Redis me thi).
 *
 * JWT khud expire hone tak valid rehta hai. Logout pe use turant band karne ke liye uski jti utni der ke liye
 * save karte hain jitna token me time bacha hai. Har request pe check hota hai, isliye jawab 60 second memory me
 * (is server pe logout turant dikhta hai; doosre server pe max 60 second baad). DB down ho to "blacklisted nahi".
 */
@Service
@Slf4j
public class TokenBlacklistService {

    private final JdbcClient jdbc;
    private final Cache<String, Boolean> recent = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(60)).maximumSize(100_000).build();

    public TokenBlacklistService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** jti ko bache hue time (remainingTtl) ke liye blacklist me daalo. */
    public void blacklistToken(String jti, Duration remainingTtl) {
        if (jti == null || jti.isBlank()) return;
        if (remainingTtl == null || remainingTtl.isNegative() || remainingTtl.isZero()) return;
        recent.put(jti, true);
        try {
            jdbc.sql("""
                    INSERT INTO revoked_tokens (jti, expires_at) VALUES (:j, :x)
                    ON CONFLICT (jti) DO UPDATE SET expires_at = EXCLUDED.expires_at
                    """).param("j", jti).param("x", OffsetDateTime.now(ZoneOffset.UTC).plus(remainingTtl)).update();
            log.info("Access token with jti [{}] blacklisted for {} seconds", jti, remainingTtl.getSeconds());
        } catch (Exception e) {
            log.warn("Failed to blacklist token [{}]: {}", jti, e.getMessage());
        }
    }

    /** Kya ye token logout ho chuka hai? */
    public boolean isBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) return false;
        Boolean cached = recent.getIfPresent(jti);
        if (cached != null) return cached;
        try {
            boolean revoked = jdbc.sql("SELECT count(*) FROM revoked_tokens WHERE jti = :j AND expires_at > now()")
                    .param("j", jti).query(Long.class).single() > 0;
            recent.put(jti, revoked);
            return revoked;
        } catch (Exception e) {
            log.warn("Failed to check token blacklist for [{}]: {}", jti, e.getMessage());
            return false;
        }
    }
}
