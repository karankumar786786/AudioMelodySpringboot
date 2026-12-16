package me.one_org.melody.Activity;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.algolia.api.SearchClient;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.recombee.api_client.RecombeeClient;
import com.recombee.api_client.api_requests.AddBookmark;
import com.recombee.api_client.api_requests.AddDetailView;
import com.recombee.api_client.api_requests.AddRating;
import com.recombee.api_client.api_requests.Batch;
import com.recombee.api_client.api_requests.DeleteBookmark;
import com.recombee.api_client.api_requests.Request;
import com.recombee.api_client.api_requests.SetItemValues;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Aspects.NoLogging;
import me.oneorg.melody.events.EventMeta;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.Topics;

/**
 * activity.v1 ka consumer (pehle streams/ ke activity + sync profiles). Har batch pe:
 * <ol>
 *   <li>Plays ko user_history me likho (event_id pe duplicate skip), naye qualified plays pe song ka
 *       total_streams +1 aur user ka history count +1 - ek transaction me.</li>
 *   <li>Saare events (play, skip, search, queue, feedback, favourite, playlist, follow) se ratings / views /
 *       bookmarks Recombee ko, aur searchCount + totalStreams Algolia ko - ek ek batch request me.</li>
 * </ol>
 * Fail ho to container 3 baar retry, phir DLQ. Recombee/Algolia dobara jaane se bachne ke liye bheje gaye
 * event ids 6 ghante yaad rakhte hain.
 */
@NoLogging
@Component
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class ActivityConsumer {

    private static final int RECOMBEE_BATCH_MAX = 5000;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final TransactionTemplate tx;
    private final RecombeeClient recombee;
    private final SearchClient algolia;
    private final String indexName;
    /** Haal me bheje event ids: rebalance ke baad wahi batch dobara aaye to Recombee/Algolia ko dobara nahi. */
    private final Cache<String, Boolean> synced = Caffeine.newBuilder().maximumSize(200_000)
            .expireAfterWrite(Duration.ofHours(6)).build();

    public ActivityConsumer(JdbcTemplate jdbc, TransactionTemplate tx, RecombeeClient recombee, SearchClient algolia,
                            @Value("${algolia.index-name}") String indexName) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.tx = tx;
        this.recombee = recombee;
        this.algolia = algolia;
        this.indexName = indexName;
    }

    /** activity.v1 ka batch (poll 5 second tak data jama karta hai). */
    @KafkaListener(id = "activity", idIsGroup = false, topics = Topics.ACTIVITY, containerFactory = "activityFactory")
    public void onBatch(List<ConsumerRecord<String, SpecificRecord>> records) throws Exception {
        List<SpecificRecord> events = new ArrayList<>();
        for (ConsumerRecord<String, SpecificRecord> r : records) {
            if (r.value() != null) events.add(r.value());
        }
        if (events.isEmpty()) return;

        List<PlayEvent> plays = events.stream().filter(PlayEvent.class::isInstance).map(PlayEvent.class::cast).toList();
        if (!plays.isEmpty()) tx.executeWithoutResult(status -> writeHistory(plays));

        List<SpecificRecord> fresh = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (SpecificRecord e : events) {
            String id = eventId(e);
            if (id != null && synced.getIfPresent(id) != null) continue;
            fresh.add(e);
            if (id != null) ids.add(id);
        }
        SyncPlan plan = SyncPlan.of(fresh);
        if (!plan.isEmpty()) {
            Map<String, Long> totals = totals(plan);
            sendToRecombee(plan, totals);
            sendToAlgolia(plan, totals);
        }
        ids.forEach(id -> synced.put(id, Boolean.TRUE));
    }

    /** Ek transaction me: history rows (event_id pe duplicate skip), naye qualified plays pe streams +1, history count +1. */
    void writeHistory(List<PlayEvent> plays) {
        Map<String, Long> streamsBySong = new HashMap<>();
        Map<String, Long> historyByUser = new HashMap<>();
        for (PlayEvent e : plays) {
            double ratio = Math.max(0.0, Math.min(1.0, e.getListenedRatio()));
            int inserted = jdbc.update("""
                    INSERT INTO user_history (id, user_id, song_id, part, listened_at)
                    SELECT ?, ?, ?, ?, ?
                     WHERE EXISTS (SELECT 1 FROM users WHERE id = ?) AND EXISTS (SELECT 1 FROM songs WHERE id = ?)
                    ON CONFLICT (id) DO NOTHING
                    """, e.getMeta().getEventId(), e.getUserId(), e.getSongId(), (int) (ratio * 100),
                    Timestamp.from(e.getMeta().getOccurredAt()), e.getUserId(), e.getSongId());
            if (inserted == 0) continue;
            historyByUser.merge(e.getUserId(), 1L, Long::sum);
            if (QualifiedStream.qualifies(ratio, e.getDurationMs())) {
                streamsBySong.merge(e.getSongId(), 1L, Long::sum);
            }
        }
        streamsBySong.forEach((songId, n) -> {
            int updated = jdbc.update("UPDATE song_metadata SET total_streams = total_streams + ?, updated_at = now() WHERE song_id = ?", n, songId);
            if (updated == 0) {
                jdbc.update("""
                        INSERT INTO song_metadata (id, song_id, total_streams) VALUES (gen_random_uuid()::text, ?, ?)
                        ON CONFLICT (song_id) DO UPDATE SET total_streams = song_metadata.total_streams + EXCLUDED.total_streams
                        """, songId, n);
            }
        });
        historyByUser.forEach((userId, n) -> jdbc.update("""
                INSERT INTO pagination_metadata (id, entity_name, total_count, active_count, blocked_count, deleted_count)
                VALUES (gen_random_uuid()::text, ?, ?, ?, 0, 0)
                ON CONFLICT (entity_name) DO UPDATE SET total_count = pagination_metadata.total_count + EXCLUDED.total_count,
                  active_count = pagination_metadata.active_count + EXCLUDED.active_count
                """, "UserHistory_" + userId, n, n));
    }

    /** Plan ki ratings / views / bookmarks + naye totalStreams ek Batch request me Recombee ko. */
    private void sendToRecombee(SyncPlan plan, Map<String, Long> totals) throws Exception {
        List<Request> requests = new ArrayList<>();
        plan.ratings.forEach(r -> requests.add(new AddRating(r.userId(), r.itemId(), r.rating()).setCascadeCreate(true)));
        plan.detailViews.forEach(v -> requests.add(new AddDetailView(v.userId(), v.itemId()).setCascadeCreate(true)));
        plan.bookmarks.forEach(b -> requests.add(b.add()
                ? new AddBookmark(b.userId(), b.itemId()).setCascadeCreate(true)
                : new DeleteBookmark(b.userId(), b.itemId())));
        totals.forEach((songId, total) -> {
            Map<String, Object> values = new HashMap<>();
            values.put("totalStreams", (int) Math.min(total, Integer.MAX_VALUE));
            requests.add(new SetItemValues(songId, values).setCascadeCreate(true));
        });
        for (int i = 0; i < requests.size(); i += RECOMBEE_BATCH_MAX) {
            // Batch me ek item fail ho (jaise na hone wala bookmark delete) to wo alag se report hota hai aur ignore.
            // Poori call fail ho to container retry karta hai.
            recombee.send(new Batch(requests.subList(i, Math.min(requests.size(), i + RECOMBEE_BATCH_MAX))));
        }
    }

    /** searchCount aur totalStreams ke partial updates Algolia ko. */
    private void sendToAlgolia(SyncPlan plan, Map<String, Long> totals) {
        List<Map<String, Object>> updates = new ArrayList<>();
        plan.searchCounts.forEach((id, n) -> updates.add(Map.of("objectID", id,
                "searchCount", Map.of("_operation", "Increment", "value", n))));
        totals.forEach((songId, total) -> updates.add(Map.of("objectID", songId, "totalStreams", total)));
        if (updates.isEmpty()) return;
        // createIfNotExists=false: telemetry se kabhi adhoora search record nahi banna chahiye.
        algolia.partialUpdateObjects(indexName, updates, false);
    }

    /** Badle hue songs ke naye totalStreams Postgres se. */
    private Map<String, Long> totals(SyncPlan plan) {
        if (plan.streamedSongs.isEmpty()) return Map.of();
        Map<String, Long> totals = new HashMap<>();
        named.query("SELECT song_id, total_streams FROM song_metadata WHERE song_id IN (:ids)",
                Map.of("ids", plan.streamedSongs),
                rs -> { totals.put(rs.getString(1), rs.getLong(2)); });
        return totals;
    }

    /** Kisi bhi Avro event se uska event_id. */
    static String eventId(SpecificRecord value) {
        var field = value.getSchema().getField("meta");
        Object meta = field == null ? null : value.get(field.pos());
        return meta instanceof EventMeta m ? m.getEventId() : null;
    }
}
