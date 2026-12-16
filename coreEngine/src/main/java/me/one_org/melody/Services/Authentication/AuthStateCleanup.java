package me.one_org.melody.Services.Authentication;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/** Har ghante expire ho chuke OTPs, blacklisted tokens aur rotated refresh tokens hatao (Redis TTL ki jagah). */
@Component
@Slf4j
public class AuthStateCleanup {

    private final JdbcClient jdbc;

    public AuthStateCleanup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT1H")
    public void cleanup() {
        try {
            int n = 0;
            for (String table : new String[] {"user_otps", "revoked_tokens", "rotated_refresh_tokens"}) {
                n += jdbc.sql("DELETE FROM " + table + " WHERE expires_at < now()").update();
            }
            if (n > 0) log.info("Removed {} expired auth rows", n);
        } catch (RuntimeException e) {
            log.warn("Auth state cleanup failed: {}", e.getMessage());
        }
    }
}
