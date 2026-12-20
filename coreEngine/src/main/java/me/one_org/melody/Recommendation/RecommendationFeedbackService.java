package me.one_org.melody.Recommendation;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.SongDto;

/**
 * Closed-loop recommendation observability & feedback persistence (Phase 1).
 *
 * Writes impressions asynchronously (non-blocking on virtual threads) so recommendation
 * endpoints never pay DB insert latency. Gracefully no-ops if JdbcTemplate is null
 * (unit tests) or if V30 tables haven't been migrated yet.
 */
@Service
@Slf4j
public class RecommendationFeedbackService {

    public static final String ALGO_RADIO_MMR = "mmr_v1";
    public static final String ALGO_SIMILAR_DISCOVERY = "discovery_v1";
    public static final String ALGO_FOR_YOU = "for_you_v1";

    public static final String SURFACE_RADIO_QUEUE = "radio_queue";
    public static final String SURFACE_SIMILAR_SONGS = "similar_songs";
    public static final String SURFACE_MADE_FOR_YOU = "made_for_you";

    private static final int DEFAULT_RETENTION_DAYS = 30;

    private final JdbcTemplate jdbc;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    public RecommendationFeedbackService(@Autowired(required = false) JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Generates a compact unique request ID for correlating impressions and outcomes. */
    public static String newRequestId() {
        return UUID.randomUUID().toString();
    }

    /** Asynchronously stores recommendation impressions without blocking the caller. */
    public void recordImpressionsAsync(
            String requestId,
            String userId,
            String surface,
            String algorithmVersion,
            String recommId,
            String seedSongId,
            List<SongDto> songs,
            String defaultSource) {
        recordImpressionsWithSourcesAsync(
                requestId, userId, surface, algorithmVersion, recommId, seedSongId, songs, null, defaultSource);
    }

    /** Asynchronously stores impressions with optional per-item source tags (e.g. {@code explore_bandit}). */
    public void recordImpressionsWithSourcesAsync(
            String requestId,
            String userId,
            String surface,
            String algorithmVersion,
            String recommId,
            String seedSongId,
            List<SongDto> songs,
            List<String> perItemSources,
            String defaultSource) {
        if (jdbc == null || songs == null || songs.isEmpty() || requestId == null || requestId.isBlank()) {
            return;
        }
        List<SongDto> snapshot = new ArrayList<>(songs);
        List<String> sourcesSnapshot = perItemSources != null ? new ArrayList<>(perItemSources) : null;
        CompletableFuture.runAsync(
                () -> writeImpressionsWithSources(requestId, userId, surface, algorithmVersion, recommId, seedSongId,
                        snapshot, sourcesSnapshot, defaultSource),
                executor
        );
    }

    void writeImpressions(
            String requestId,
            String userId,
            String surface,
            String algorithmVersion,
            String recommId,
            String seedSongId,
            List<SongDto> songs,
            String defaultSource) {
        writeImpressionsWithSources(requestId, userId, surface, algorithmVersion, recommId, seedSongId,
                songs, null, defaultSource);
    }

    void writeImpressionsWithSources(
            String requestId,
            String userId,
            String surface,
            String algorithmVersion,
            String recommId,
            String seedSongId,
            List<SongDto> songs,
            List<String> perItemSources,
            String defaultSource) {
        try {
            List<Object[]> batchArgs = new ArrayList<>(songs.size());
            String fallback = defaultSource != null ? defaultSource : "hybrid";
            for (int i = 0; i < songs.size(); i++) {
                SongDto s = songs.get(i);
                if (s == null || s.id() == null || s.id().isBlank()) continue;
                String source = (perItemSources != null && i < perItemSources.size()
                        && perItemSources.get(i) != null && !perItemSources.get(i).isBlank())
                        ? perItemSources.get(i)
                        : fallback;
                batchArgs.add(new Object[]{
                        requestId,
                        userId,
                        surface,
                        algorithmVersion,
                        recommId,
                        seedSongId,
                        s.id(),
                        "SONG",
                        (short) i,
                        source
                });
            }
            if (batchArgs.isEmpty()) return;

            jdbc.batchUpdate("""
                    INSERT INTO recommendation_impressions
                        (request_id, user_id, surface, algorithm_version, recomm_id, seed_song_id,
                         item_id, item_type, position, source)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (request_id, item_id) DO NOTHING
                    """, batchArgs);
        } catch (Exception e) {
            log.debug("[REC-FEEDBACK] Skipped impression write for request {}: {}", requestId, e.getMessage());
        }
    }

    /** Records an observed user outcome (play, skip, complete, like, dislike, share) tied to a request. */
    public void recordOutcome(
            String requestId,
            String userId,
            String itemId,
            String action,
            Integer listenedMs,
            Integer durationMs,
            Double listenedRatio,
            Integer skippedAtMs,
            double reward) {
        if (jdbc == null || requestId == null || requestId.isBlank() || itemId == null || itemId.isBlank()) {
            return;
        }
        try {
            Long impressionId = jdbc.query(
                    "SELECT id FROM recommendation_impressions WHERE request_id = ? AND item_id = ? LIMIT 1",
                    rs -> rs.next() ? rs.getLong(1) : null,
                    requestId, itemId
            );
            jdbc.update("""
                    INSERT INTO recommendation_outcomes
                        (impression_id, request_id, user_id, item_id, action,
                         listened_ms, duration_ms, listened_ratio, skipped_at_ms, reward)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    impressionId,
                    requestId,
                    userId,
                    itemId,
                    action,
                    listenedMs,
                    durationMs,
                    listenedRatio,
                    skippedAtMs,
                    reward
            );
        } catch (Exception e) {
            log.debug("[REC-FEEDBACK] Skipped outcome write for {}/{}: {}", requestId, itemId, e.getMessage());
        }
    }

    /** Pre-aggregates impressions & outcomes for a UTC day into recommendation_daily_metrics. */
    public int rollupDailyMetrics(LocalDate day) {
        if (jdbc == null || day == null) return 0;
        try {
            return jdbc.update("""
                    INSERT INTO recommendation_daily_metrics (
                        day, surface, algorithm_version, source,
                        impressions, plays, qualified_streams, completions,
                        fast_skips_10s, likes, dislikes, shares,
                        unique_items_shown, reward_sum
                    )
                    SELECT
                        ?::date AS day,
                        i.surface,
                        i.algorithm_version,
                        i.source,
                        COUNT(DISTINCT i.id) AS impressions,
                        COUNT(CASE WHEN o.action IN ('play', 'complete') THEN 1 END) AS plays,
                        COUNT(CASE WHEN o.action IN ('play', 'complete')
                                    AND (COALESCE(o.listened_ms, 0) >= 30000 OR COALESCE(o.listened_ratio, 0) >= 0.5) THEN 1 END) AS qualified_streams,
                        COUNT(CASE WHEN o.action = 'complete' OR COALESCE(o.listened_ratio, 0) >= 0.9 THEN 1 END) AS completions,
                        COUNT(CASE WHEN o.action = 'skip' AND COALESCE(o.skipped_at_ms, 0) <= 10000 THEN 1 END) AS fast_skips_10s,
                        COUNT(CASE WHEN o.action = 'like' THEN 1 END) AS likes,
                        COUNT(CASE WHEN o.action = 'dislike' THEN 1 END) AS dislikes,
                        COUNT(CASE WHEN o.action = 'share' THEN 1 END) AS shares,
                        COUNT(DISTINCT i.item_id) AS unique_items_shown,
                        COALESCE(SUM(o.reward), 0) AS reward_sum
                    FROM recommendation_impressions i
                    LEFT JOIN recommendation_outcomes o ON o.impression_id = i.id
                    WHERE i.created_at >= ?::date
                      AND i.created_at < (?::date + INTERVAL '1 day')
                    GROUP BY i.surface, i.algorithm_version, i.source
                    ON CONFLICT (day, surface, algorithm_version, source) DO UPDATE SET
                        impressions        = EXCLUDED.impressions,
                        plays              = EXCLUDED.plays,
                        qualified_streams  = EXCLUDED.qualified_streams,
                        completions        = EXCLUDED.completions,
                        fast_skips_10s     = EXCLUDED.fast_skips_10s,
                        likes              = EXCLUDED.likes,
                        dislikes           = EXCLUDED.dislikes,
                        shares             = EXCLUDED.shares,
                        unique_items_shown = EXCLUDED.unique_items_shown,
                        reward_sum         = EXCLUDED.reward_sum
                    """, day, day, day);
        } catch (Exception e) {
            log.warn("[REC-FEEDBACK] Daily metrics rollup failed for {}: {}", day, e.getMessage());
            return 0;
        }
    }

    /** Deletes raw impression & outcome rows older than retentionDays (daily rollups stay forever). */
    public int pruneOldRecords(int retentionDays) {
        if (jdbc == null) return 0;
        int days = retentionDays > 0 ? retentionDays : DEFAULT_RETENTION_DAYS;
        try {
            int deletedOutcomes = jdbc.update(
                    "DELETE FROM recommendation_outcomes WHERE occurred_at < now() - (? || ' days')::interval",
                    days
            );
            int deletedImpressions = jdbc.update(
                    "DELETE FROM recommendation_impressions WHERE created_at < now() - (? || ' days')::interval",
                    days
            );
            if (deletedImpressions > 0 || deletedOutcomes > 0) {
                log.info("[REC-FEEDBACK] Pruned {} impressions and {} outcomes older than {} days",
                        deletedImpressions, deletedOutcomes, days);
            }
            return deletedImpressions + deletedOutcomes;
        } catch (Exception e) {
            log.warn("[REC-FEEDBACK] Pruning failed: {}", e.getMessage());
            return 0;
        }
    }
}
