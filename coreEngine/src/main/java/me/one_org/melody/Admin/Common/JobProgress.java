package me.one_org.melody.Admin.Common;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Upload job -> progress DTO (Django core/helpers.to_job_progress_dto jaisa hi): har stage
 * (queue -> transcoding -> Recombee -> Algolia -> finalize) ka status, start/end aur time.
 * Job row JdbcClient se Map (snake_case columns). Timestamps naive UTC (DB TIMESTAMP).
 */
public final class JobProgress {

    private JobProgress() {}

    /** Milliseconds padhne layak: "850ms" / "12.3s" / "-". */
    static String formatMs(Long ms) {
        if (ms == null) return "-";
        if (ms < 1000) return ms + "ms";
        return String.format("%.1fs", ms / 1000.0);
    }

    static Long diffMs(LocalDateTime to, LocalDateTime from) {
        if (to == null || from == null) return null;
        return Duration.between(from, to).toMillis();
    }

    private static Long lng(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    private static boolean bool(Object o) {
        return Boolean.TRUE.equals(o);
    }

    private static Map<String, Object> stage(String name, String label, String status, LocalDateTime start,
                                             LocalDateTime end, Long durationMs) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stageName", name);
        m.put("label", label);
        m.put("status", status);
        m.put("startedAt", AdminJson.iso(start));
        m.put("completedAt", AdminJson.iso(end));
        m.put("durationMs", durationMs);
        m.put("formattedDuration", formatMs(durationMs));
        return m;
    }

    /** Job row ka progress DTO. {@code now} tests ke liye. */
    public static Map<String, Object> toDto(Map<String, Object> job, LocalDateTime now) {
        String stageNow = job.get("current_stage") == null ? "QUEUED" : (String) job.get("current_stage");
        String status = job.get("status") == null ? "PENDING" : (String) job.get("status");
        boolean reprocess = bool(job.get("is_video_reprocess")) || bool(job.get("is_audio_reprocess"));
        boolean failed = "FAILED".equals(status);

        LocalDateTime created = AdminJson.local(job.get("created_at"));
        LocalDateTime completed = AdminJson.local(job.get("completed_at"));
        LocalDateTime searchSaved = AdminJson.local(job.get("search_saved_at"));
        LocalDateTime transcoded = AdminJson.local(job.get("transcoded_at"));
        LocalDateTime transStarted = AdminJson.local(job.get("transcoding_started_at"));
        LocalDateTime recoSaved = AdminJson.local(job.get("recommendation_saved_at"));
        LocalDateTime failedAt = AdminJson.local(job.get("failed_at"));

        // Kul kitna time laga
        Long elapsedTotal = lng(job.get("total_duration_ms"));
        if (elapsedTotal == null && created != null) {
            if ("COMPLETED".equals(status)) {
                elapsedTotal = diffMs(firstNonNull(completed, searchSaved, transcoded, created), created);
            } else if (failed) {
                elapsedTotal = diffMs(firstNonNull(failedAt, searchSaved, transcoded, created), created);
            } else {
                elapsedTotal = diffMs(now, created);
            }
        }

        // Abhi wale stage me kitna time
        Long stageElapsed = null;
        if ("PROCESSING".equals(status) || "PENDING".equals(status)) {
            LocalDateTime start = switch (stageNow) {
                case "TRANSCODING" -> firstNonNull(transStarted, created);
                case "RECOMMENDATION_INDEXING" -> firstNonNull(transcoded, created);
                case "SEARCH_INDEXING" -> firstNonNull(recoSaved, created);
                case "FINALIZING" -> firstNonNull(searchSaved, transcoded, created);
                default -> created;
            };
            Long d = diffMs(now, start);
            stageElapsed = d == null ? null : Math.max(0, d);
        }

        List<Map<String, Object>> stages = new ArrayList<>();

        // 1. QUEUED
        String qStatus = "COMPLETED";
        Long qDur = null;
        if (transStarted != null) {
            qDur = diffMs(transStarted, created);
        } else if (failed && "QUEUED".equals(stageNow)) {
            qStatus = "FAILED";
            qDur = diffMs(firstNonNull(failedAt, created), created);
        } else if ("PENDING".equals(status) || "PROCESSING".equals(status)) {
            qStatus = "IN_PROGRESS";
            qDur = diffMs(now, created);
        }
        stages.add(stage("QUEUED", "Queue & Pickup", qStatus, created, transStarted, qDur));

        LocalDateTime failEnd = failed && failedAt != null ? failedAt : now;

        // 2. TRANSCODING
        String tStatus;
        Long tDur = lng(job.get("transcoding_duration_ms"));
        if (transcoded != null) {
            tStatus = "COMPLETED";
        } else if ("TRANSCODING".equals(stageNow)) {
            tStatus = failed ? "FAILED" : "IN_PROGRESS";
            if (tDur == null && transStarted != null) tDur = diffMs(failEnd, transStarted);
        } else {
            tStatus = transStarted == null ? "PENDING" : "COMPLETED";
        }
        stages.add(stage("TRANSCODING", "Transcoding & Packaging", tStatus, transStarted, transcoded, tDur));

        // 3. RECOMMENDATION INDEXING (Recombee)
        String rStatus;
        Long rDur = lng(job.get("recommendation_duration_ms"));
        if (reprocess) {
            rStatus = "SKIPPED";
        } else if (bool(job.get("saved_in_recommendation"))) {
            rStatus = "COMPLETED";
        } else if ("RECOMMENDATION_INDEXING".equals(stageNow)) {
            rStatus = failed ? "FAILED" : "IN_PROGRESS";
            if (rDur == null && transcoded != null) rDur = diffMs(failEnd, transcoded);
        } else if (transcoded == null) {
            rStatus = "PENDING";
        } else {
            rStatus = "COMPLETED".equals(status) ? "COMPLETED" : "PENDING";
        }
        stages.add(stage("RECOMMENDATION_INDEXING", "Recombee Indexing", rStatus, transcoded, recoSaved, rDur));

        // 4. SEARCH INDEXING (Algolia)
        String sStatus;
        Long sDur = lng(job.get("search_duration_ms"));
        if (reprocess) {
            sStatus = "SKIPPED";
        } else if (bool(job.get("saved_in_search"))) {
            sStatus = "COMPLETED";
        } else if ("SEARCH_INDEXING".equals(stageNow)) {
            sStatus = failed ? "FAILED" : "IN_PROGRESS";
            if (sDur == null && recoSaved != null) sDur = diffMs(failEnd, recoSaved);
        } else if (recoSaved == null) {
            sStatus = "PENDING";
        } else {
            sStatus = "COMPLETED".equals(status) ? "COMPLETED" : "PENDING";
        }
        stages.add(stage("SEARCH_INDEXING", "Algolia Search Sync", sStatus, recoSaved, searchSaved, sDur));

        // 5. FINALIZING
        String fStatus;
        Long fDur = lng(job.get("finalize_duration_ms"));
        LocalDateTime fStart = firstNonNull(searchSaved, transcoded);
        if ("COMPLETED".equals(status)) {
            fStatus = "COMPLETED";
        } else if ("FINALIZING".equals(stageNow)) {
            fStatus = failed ? "FAILED" : "IN_PROGRESS";
            if (fDur == null && fStart != null) fDur = diffMs(failEnd, fStart);
        } else {
            fStatus = failed ? "FAILED" : "PENDING";
        }
        stages.add(stage("FINALIZING", reprocess ? "Update Song Record" : "Finalize & Publish", fStatus, fStart,
                completed, fDur));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", job.get("id"));
        m.put("title", job.getOrDefault("title", ""));
        m.put("artistName", job.getOrDefault("artist_name", ""));
        m.put("songId", job.getOrDefault("song_id", ""));
        m.put("imageKey", job.getOrDefault("image_key", ""));
        m.put("videoKey", job.get("video_key"));
        m.put("fullVideoKey", job.get("full_video_key"));
        m.put("duration", job.get("duration"));
        m.put("status", status);
        m.put("currentStage", stageNow);
        m.put("transcodingAttempt", job.get("transcoding_attempt") == null ? 0 : job.get("transcoding_attempt"));
        m.put("isVideoReprocess", bool(job.get("is_video_reprocess")));
        m.put("isAudioReprocess", bool(job.get("is_audio_reprocess")));
        m.put("createdAt", AdminJson.iso(created));
        m.put("transcodingStartedAt", AdminJson.iso(transStarted));
        m.put("transcodedAt", AdminJson.iso(transcoded));
        m.put("recommendationSavedAt", AdminJson.iso(recoSaved));
        m.put("searchSavedAt", AdminJson.iso(searchSaved));
        m.put("completedAt", AdminJson.iso(completed));
        m.put("failedAt", AdminJson.iso(failedAt));
        m.put("failureReason", job.get("failure_reason"));
        m.put("transcodingDurationMs", lng(job.get("transcoding_duration_ms")));
        m.put("recommendationDurationMs", lng(job.get("recommendation_duration_ms")));
        m.put("searchDurationMs", lng(job.get("search_duration_ms")));
        m.put("finalizeDurationMs", lng(job.get("finalize_duration_ms")));
        m.put("totalDurationMs", lng(job.get("total_duration_ms")));
        m.put("elapsedTotalMs", elapsedTotal);
        m.put("currentStageElapsedMs", stageElapsed);
        m.put("stages", stages);
        return m;
    }

    public static Map<String, Object> toDto(Map<String, Object> job) {
        return toDto(job, LocalDateTime.now(ZoneOffset.UTC));
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T v : values) if (v != null) return v;
        return null;
    }
}
