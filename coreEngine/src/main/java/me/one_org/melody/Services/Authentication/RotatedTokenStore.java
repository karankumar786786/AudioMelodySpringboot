package me.one_org.melody.Services.Authentication;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Rotate hue purane refresh tokens ka grace record (table rotated_refresh_tokens, V22): do tab / do request ek saath
 * refresh karein to purana token kuch der chalta rahe. Token ka sirf SHA-256 hash save hota hai.
 */
@Component
public class RotatedTokenStore {

    private final JdbcClient jdbc;

    public RotatedTokenStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(String oldToken, String sessionId, Duration grace) {
        String h = OtpStore.hash(oldToken);
        jdbc.sql("DELETE FROM rotated_refresh_tokens WHERE token_hash = :h").param("h", h).update();
        jdbc.sql("INSERT INTO rotated_refresh_tokens (token_hash, session_id, expires_at) VALUES (:h, :s, :x)")
                .param("h", h).param("s", sessionId).param("x", OffsetDateTime.now(ZoneOffset.UTC).plus(grace)).update();
    }

    public boolean inGrace(String token, String sessionId) {
        return jdbc.sql("""
                SELECT count(*) FROM rotated_refresh_tokens WHERE token_hash = :h AND session_id = :s AND expires_at > now()
                """).param("h", OtpStore.hash(token)).param("s", sessionId).query(Long.class).single() > 0;
    }

    public void remove(String token) {
        jdbc.sql("DELETE FROM rotated_refresh_tokens WHERE token_hash = :h").param("h", OtpStore.hash(token)).update();
    }
}
