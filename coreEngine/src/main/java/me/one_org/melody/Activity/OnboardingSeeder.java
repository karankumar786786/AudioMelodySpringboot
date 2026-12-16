package me.one_org.melody.Activity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.recombee.api_client.RecombeeClient;
import com.recombee.api_client.api_requests.AddRating;
import com.recombee.api_client.api_requests.Batch;
import com.recombee.api_client.api_requests.Request;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Events.TelemetryEvents;

/**
 * Onboarding ke baad naye user ke recommendations "garam" karta hai: chune hue har artist ke top 3 gaano pe
 * Recombee rating (90% sunne jitni). Pehle ye user.lifecycle.v1 topic se streams/ karta tha; ab topic nahi,
 * to commit ke baad yahin background me.
 */
@Component
@Slf4j
public class OnboardingSeeder {

    private final NamedParameterJdbcTemplate named;
    private final RecombeeClient recombee;

    public OnboardingSeeder(NamedParameterJdbcTemplate named, RecombeeClient recombee) {
        this.named = named;
        this.recombee = recombee;
    }

    /** Onboarding save hone (commit) ke baad, request ko roke bina. Fail ho to sirf warning. */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOnboarded(TelemetryEvents.OnboardingSeededEvent e) {
        List<String> artists = e.followedArtistIds();
        if (artists == null || artists.isEmpty()) return;
        try {
            List<Request> ratings = new ArrayList<>();
            double rating = SyncPlan.playRating(0.95);
            topSongs(artists).forEach(songId ->
                    ratings.add(new AddRating(e.userId(), songId, rating).setCascadeCreate(true)));
            if (!ratings.isEmpty()) recombee.send(new Batch(ratings));
            log.debug("Seeded {} ratings for onboarded user", ratings.size());
        } catch (Exception ex) {
            log.warn("Recombee onboarding seed failed: {}", ex.getMessage());
        }
    }

    /** Har artist ke max 3 sabse zyada sune gaane. */
    List<String> topSongs(List<String> artistIds) {
        return named.queryForList("""
                SELECT id FROM (
                  SELECT s.id, ROW_NUMBER() OVER (PARTITION BY a.id ORDER BY COALESCE(m.total_streams, 0) DESC, s.created_at DESC) AS rn
                    FROM artists a
                    JOIN songs s ON s.status = 'ACTIVE' AND LOWER(s.artist_name) LIKE '%' || LOWER(a.name) || '%'
                    LEFT JOIN song_metadata m ON m.song_id = s.id
                   WHERE a.id IN (:ids)
                ) ranked WHERE rn <= 3
                """, Map.of("ids", artistIds), String.class);
    }
}
