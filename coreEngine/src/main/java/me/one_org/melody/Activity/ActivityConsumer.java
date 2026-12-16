package me.one_org.melody.Activity;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.analytics.SongDayStats;
import me.oneorg.melody.events.analytics.SongQualityStats;
import me.oneorg.melody.events.analytics.SongSecondStats;
import me.oneorg.melody.events.Topics;

/**
 * activity.v1 ka consumer (pehle streams/ ke activity + sync profiles). Har batch pe:
 * <ol>
 *   <li>Plays ko user_history me likho (event_id pe duplicate skip), naye qualified plays pe song ka
 *       total_streams +1 aur user ka history count +1 - ek transaction me.</li>
 *   <li>Usi transaction me song analytics: naye plays (jinki history row abhi bani) aur naye skips se
 *       heatmap (song_timeline), din ke totals (song_listen_daily) aur quality (song_quality_daily) me jodo.
 *       History row event_id pe unique hai, isliye replay pe play analytics dobara nahi judte.</li>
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
        // Skips ki history row nahi hoti: duplicate ko yaad rakhe event ids se pehchano (restart ke baad replay
        // me kabhi kabhaar ek skip do baar gin sakta hai - chhota, maana hua trade-off)
        List<SkipEvent> skips = events.stream().filter(SkipEvent.class::isInstance).map(SkipEvent.class::cast)
                .filter(e -> synced.getIfPresent(e.getMeta().getEventId()) == null).toList();
        if (!plays.isEmpty() || !skips.isEmpty()) {
            tx.executeWithoutResult(status -> writeAnalytics(writeHistory(plays), skips));
        }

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

    /**
     * History rows (event_id pe duplicate skip), naye qualified plays pe streams +1, history count +1.
     * @return sirf wo plays jinki row abhi bani (inhi ke analytics judte hain)
     */
    List<PlayEvent> writeHistory(List<PlayEvent> plays) {
        List<PlayEvent> inserted = new ArrayList<>();
        Map<String, Long> streamsBySong = new HashMap<>();
        Map<String, Long> historyByUser = new HashMap<>();
        for (PlayEvent e : plays) {
            double ratio = Math.max(0.0, Math.min(1.0, e.getListenedRatio()));
            int rows = jdbc.update("""
                    INSERT INTO user_history (id, user_id, song_id, part, listened_at)
                    SELECT ?, ?, ?, ?, ?
                     WHERE EXISTS (SELECT 1 FROM users WHERE id = ?) AND EXISTS (SELECT 1 FROM songs WHERE id = ?)
                    ON CONFLICT (id) DO NOTHING
                    """, e.getMeta().getEventId(), e.getUserId(), e.getSongId(), (int) (ratio * 100),
                    Timestamp.from(e.getMeta().getOccurredAt()), e.getUserId(), e.getSongId());
            if (rows == 0) continue;
            inserted.add(e);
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
        return inserted;
    }

    /** Naye plays + skips ke analytics deltas jodo aur tables me add karo (totals pe +, overwrite nahi). */
    void writeAnalytics(List<PlayEvent> plays, List<SkipEvent> skips) {
        Map<String, SongSecondStats> seconds = new LinkedHashMap<>();
        Map<String, SongDayStats> days = new LinkedHashMap<>();
        Map<String, SongQualityStats> quality = new LinkedHashMap<>();
        for (PlayEvent e : plays) {
            SongAnalytics.secondDeltas(e).values().forEach(x -> seconds.merge(x.getSongId() + "|" + x.getSec(), x, SongAnalytics::sum));
            SongDayStats d = SongAnalytics.playDay(e);
            days.merge(d.getSongId() + "|" + d.getDay(), d, SongAnalytics::sum);
            SongQualityStats q = SongAnalytics.qualityDelta(e);
            quality.merge(q.getSongId() + "|" + q.getDay() + "|" + q.getQuality() + "|" + q.getPlatform(), q, SongAnalytics::sum);
        }
        for (SkipEvent e : skips) {
            SongDayStats d = SongDayStats.newBuilder().setSongId(e.getSongId())
                    .setDay(SongAnalytics.utcDay(e.getMeta().getOccurredAt())).setSkips(1).build();
            days.merge(d.getSongId() + "|" + d.getDay(), d, SongAnalytics::sum);
        }
        List<SongSecondStats> secs = new ArrayList<>(seconds.values());
        if (!secs.isEmpty()) jdbc.batchUpdate("""
                INSERT INTO song_timeline (song_id, sec, listens, exits, skips, seeks_away, seeks_into)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (song_id, sec) DO UPDATE SET listens = song_timeline.listens + EXCLUDED.listens,
                  exits = song_timeline.exits + EXCLUDED.exits, skips = song_timeline.skips + EXCLUDED.skips,
                  seeks_away = song_timeline.seeks_away + EXCLUDED.seeks_away,
                  seeks_into = song_timeline.seeks_into + EXCLUDED.seeks_into
                """, secs, secs.size(), (ps, r) -> {
            ps.setString(1, r.getSongId());
            ps.setInt(2, r.getSec());
            ps.setLong(3, r.getListens());
            ps.setLong(4, r.getExits());
            ps.setLong(5, r.getSkips());
            ps.setLong(6, r.getSeeksAway());
            ps.setLong(7, r.getSeeksInto());
        });
        List<SongDayStats> dayRows = new ArrayList<>(days.values());
        if (!dayRows.isEmpty()) jdbc.batchUpdate("""
                INSERT INTO song_listen_daily (song_id, day, plays, qualified_streams, completions, skips, listened_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (song_id, day) DO UPDATE SET plays = song_listen_daily.plays + EXCLUDED.plays,
                  qualified_streams = song_listen_daily.qualified_streams + EXCLUDED.qualified_streams,
                  completions = song_listen_daily.completions + EXCLUDED.completions,
                  skips = song_listen_daily.skips + EXCLUDED.skips,
                  listened_ms = song_listen_daily.listened_ms + EXCLUDED.listened_ms
                """, dayRows, dayRows.size(), (ps, r) -> {
            ps.setString(1, r.getSongId());
            ps.setObject(2, r.getDay());
            ps.setLong(3, r.getPlays());
            ps.setLong(4, r.getQualifiedStreams());
            ps.setLong(5, r.getCompletions());
            ps.setLong(6, r.getSkips());
            ps.setLong(7, r.getListenedMs());
        });
        List<SongQualityStats> qRows = new ArrayList<>(quality.values());
        if (!qRows.isEmpty()) jdbc.batchUpdate("""
                INSERT INTO song_quality_daily (song_id, day, quality, platform, plays, listened_ms, startup_ms_sum,
                                                startup_samples, rebuffer_count, rebuffer_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (song_id, day, quality, platform) DO UPDATE SET plays = song_quality_daily.plays + EXCLUDED.plays,
                  listened_ms = song_quality_daily.listened_ms + EXCLUDED.listened_ms,
                  startup_ms_sum = song_quality_daily.startup_ms_sum + EXCLUDED.startup_ms_sum,
                  startup_samples = song_quality_daily.startup_samples + EXCLUDED.startup_samples,
                  rebuffer_count = song_quality_daily.rebuffer_count + EXCLUDED.rebuffer_count,
                  rebuffer_ms = song_quality_daily.rebuffer_ms + EXCLUDED.rebuffer_ms
                """, qRows, qRows.size(), (ps, r) -> {
            ps.setString(1, r.getSongId());
            ps.setObject(2, r.getDay());
            ps.setString(3, r.getQuality());
            ps.setString(4, r.getPlatform());
            ps.setLong(5, r.getPlays());
            ps.setLong(6, r.getListenedMs());
            ps.setLong(7, r.getStartupMsSum());
            ps.setLong(8, r.getStartupSamples());
            ps.setLong(9, r.getRebufferCount());
            ps.setLong(10, r.getRebufferMs());
        });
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
