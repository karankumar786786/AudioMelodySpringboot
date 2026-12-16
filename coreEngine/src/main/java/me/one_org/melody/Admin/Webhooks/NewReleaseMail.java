package me.one_org.melody.Admin.Webhooks;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Events.Kafka.OutboxWriter;
import me.one_org.melody.Queue.MailQueue;
import me.one_org.melody.Recommendation.Recombee;
import me.oneorg.melody.events.Topics;

/**
 * Naya gaana live hua -> uske artists ke ACTIVE followers ko email (pehle streams ka NewReleaseNotifier tha).
 * Har email ek outbox row (notification.email.v1); EmailConsumer retries ke saath bhejta hai.
 * Default band: MELODY_NEW_RELEASE_EMAILS_ENABLED=true se chalu hota hai.
 */
@Component
@Slf4j
public class NewReleaseMail {

    private final JdbcClient jdbc;
    private final OutboxWriter outbox;
    private final boolean enabled;

    public NewReleaseMail(JdbcClient jdbc, OutboxWriter outbox,
                          @Value("${melody.new-release-emails.enabled:${MELODY_NEW_RELEASE_EMAILS_ENABLED:false}}") boolean enabled) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.enabled = enabled;
    }

    /** Naye song ke artists ke followers ke liye emails line me lagao. Kitne lage, wo lautao. */
    public int songReleased(String title, String artistName) {
        if (!enabled || artistName == null || artistName.isBlank()) return 0;
        List<String> names = Recombee.parseArtists(artistName).stream().map(String::toLowerCase).toList();
        if (names.isEmpty()) return 0;
        List<String> emails = jdbc.sql("""
                SELECT DISTINCT u.email
                  FROM (SELECT DISTINCT ON (user_id, artist_id) user_id, artist_id, event_type
                          FROM artist_follow_events
                         WHERE artist_id IN (SELECT id FROM artists WHERE lower(name) IN (:names))
                         ORDER BY user_id, artist_id, created_at DESC) latest
                  JOIN users u ON u.id = latest.user_id
                 WHERE latest.event_type = 'FOLLOW' AND u.status = 'ACTIVE'
                """).param("names", names).query(String.class).list();
        String t = title == null || title.isBlank() ? "a new song" : title;
        for (String email : emails) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("to", email);
            payload.put("kind", "NEW_RELEASE");
            payload.put("subject", artistName + " released " + t);
            payload.put("body", artistName + " just released \"" + t + "\" on One Melody. Open the app to listen.");
            payload.put("attempt", 0);
            outbox.write(Topics.EMAIL, MailQueue.addressKey(email), payload);
        }
        log.info("New release '{}': queued {} follower emails", t, emails.size());
        return emails.size();
    }
}
