package me.one_org.melody.Activity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.algolia.api.SearchClient;
import com.recombee.api_client.RecombeeClient;
import com.recombee.api_client.api_requests.AddBookmark;
import com.recombee.api_client.api_requests.AddDetailView;
import com.recombee.api_client.api_requests.AddRating;
import com.recombee.api_client.api_requests.Batch;
import com.recombee.api_client.api_requests.DeleteBookmark;
import com.recombee.api_client.api_requests.Request;
import com.recombee.api_client.api_requests.SetItemValues;

import lombok.extern.slf4j.Slf4j;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.analytics.SongDayStats;
import me.oneorg.melody.events.analytics.SongQualityStats;
import me.oneorg.melody.events.analytics.SongSecondStats;

/**
 * Activity events se Postgres ke totals aur Recombee / Algolia sync (pehle ActivityConsumer ke andar tha).
 * Ab hourly lake job (Lake/HourlyAggregator) isse chalata hai:
 * <ol>
 *   <li>{@link #addStreams}: qualified plays pe song_metadata.total_streams me +n.</li>
 *   <li>{@link #writeAnalytics}: heatmap (song_timeline), din ke totals (song_listen_daily), quality (song_quality_daily).</li>
 *   <li>{@link #sync}: ratings / views / bookmarks Recombee ko, searchCount + naye totalStreams Algolia ko.</li>
 * </ol>
 * Pehle dono Postgres wale kaam caller ke transaction me; sync commit ke baad (bahar ki services).
 */
@Component
@Slf4j
public class ActivityTotals {

    private static final int RECOMBEE_BATCH_MAX = 5000;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final RecombeeClient recombee;
    private final SearchClient algolia;
    private final String indexName;

    public ActivityTotals(JdbcTemplate jdbc, RecombeeClient recombee, SearchClient algolia,
                          @Value("${algolia.index-name}") String indexName) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.recombee = recombee;
        this.algolia = algolia;
        this.indexName = indexName;
    }

    /** Qualified plays (30 second rule) ke hisaab se har song ka total_streams badhao. */
    public void addStreams(List<PlayEvent> plays) {
        Map<String, Long> streamsBySong = new HashMap<>();
        for (PlayEvent e : plays) {
            double ratio = Math.max(0.0, Math.min(1.0, e.getListenedRatio()));
            if (QualifiedStream.qualifies(ratio, e.getDurationMs())) streamsBySong.merge(e.getSongId(), 1L, Long::sum);
        }
        streamsBySong.forEach((songId, n) -> jdbc.update("""
                INSERT INTO song_metadata (id, song_id, total_streams) VALUES (gen_random_uuid()::text, ?, ?)
                ON CONFLICT (song_id) DO UPDATE SET total_streams = song_metadata.total_streams + EXCLUDED.total_streams,
                  updated_at = now()
                """, songId, n));
    }

    /** Plan Recombee + Algolia ko (commit ke baad). Fail ho to log - agle events phir bhejenge. */
    public void sync(SyncPlan plan) {
        if (plan.isEmpty()) return;
        Map<String, Long> totals = totals(plan);
        try {
            sendToRecombee(plan, totals);
        } catch (Exception e) {
            log.error("[ACTIVITY] Recombee sync failed ({} ratings): {}", plan.ratings.size(), e.getMessage());
        }
        try {
            sendToAlgolia(plan, totals);
        } catch (RuntimeException e) {
            log.error("[ACTIVITY] Algolia sync failed ({} search counts): {}", plan.searchCounts.size(), e.getMessage());
        }
    }

    /** Naye plays + skips ke analytics deltas jodo aur tables me add karo (totals pe +, overwrite nahi). */
    public void writeAnalytics(List<PlayEvent> plays, List<SkipEvent> skips) {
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
    void sendToRecombee(SyncPlan plan, Map<String, Long> totals) throws Exception {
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
    void sendToAlgolia(SyncPlan plan, Map<String, Long> totals) {
        List<Map<String, Object>> updates = new ArrayList<>();
        plan.searchCounts.forEach((id, n) -> updates.add(Map.of("objectID", id,
                "searchCount", Map.of("_operation", "Increment", "value", n))));
        totals.forEach((songId, total) -> updates.add(Map.of("objectID", songId, "totalStreams", total)));
        if (updates.isEmpty()) return;
        // createIfNotExists=false: telemetry se kabhi adhoora search record nahi banna chahiye.
        algolia.partialUpdateObjects(indexName, updates, false);
    }

    /** Badle hue songs ke naye totalStreams Postgres se. */
    Map<String, Long> totals(SyncPlan plan) {
        if (plan.streamedSongs.isEmpty()) return Map.of();
        Map<String, Long> totals = new HashMap<>();
        named.query("SELECT song_id, total_streams FROM song_metadata WHERE song_id IN (:ids)",
                Map.of("ids", plan.streamedSongs),
                rs -> { totals.put(rs.getString(1), rs.getLong(2)); });
        return totals;
    }
}
