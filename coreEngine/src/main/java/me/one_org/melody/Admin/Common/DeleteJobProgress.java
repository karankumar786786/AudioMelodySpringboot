package me.one_org.melody.Admin.Common;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Delete job -> progress DTO (Django core/helpers.to_delete_job_progress_dto jaisa): har stage
 * (queue -> Algolia -> Recombee -> ImageKit -> S3 -> hard delete) ka status, start/end aur time.
 */
public final class DeleteJobProgress {

    private DeleteJobProgress() {}

    public static Map<String, Object> toDto(Map<String, Object> job) {
        return toDto(job, LocalDateTime.now(ZoneOffset.UTC));
    }

    public static Map<String, Object> toDto(Map<String, Object> job, LocalDateTime now) {
        String stage = job.get("current_stage") == null ? "QUEUED" : (String) job.get("current_stage");
        String status = job.get("status") == null ? "PENDING" : (String) job.get("status");
        boolean failed = "FAILED".equals(status);
        boolean running = "IN_PROGRESS".equals(status) || "PENDING".equals(status);

        LocalDateTime created = t(job, "created_at");
        LocalDateTime started = t(job, "started_at");
        LocalDateTime search = t(job, "search_deleted_at");
        LocalDateTime rec = t(job, "recommendation_deleted_at");
        LocalDateTime ik = t(job, "imagekit_deleted_at");
        LocalDateTime s3 = t(job, "s3_deleted_at");
        LocalDateTime completed = t(job, "completed_at");
        LocalDateTime failedAt = t(job, "failed_at");
        LocalDateTime failEnd = failed && failedAt != null ? failedAt : now;

        Long elapsed = lng(job.get("total_duration_ms"));
        if (elapsed == null && created != null) {
            if ("COMPLETED".equals(status)) elapsed = JobProgress.diffMs(first(completed, s3, created), created);
            else if (failed) elapsed = JobProgress.diffMs(first(failedAt, created), created);
            else elapsed = JobProgress.diffMs(now, created);
        }

        Long stageElapsed = null;
        if (running) {
            LocalDateTime start = switch (stage) {
                case "SEARCH_DELETED" -> first(started, created);
                case "RECOMMENDATION_DELETED" -> first(search, created);
                case "IMAGEKIT_DELETED" -> first(rec, created);
                case "S3_DELETED" -> first(ik, created);
                case "COMPLETED" -> first(s3, created);
                default -> created;
            };
            Long d = JobProgress.diffMs(now, start);
            stageElapsed = d == null ? null : Math.max(0, d);
        }

        List<Map<String, Object>> stages = new ArrayList<>();

        // 1. Queue
        String qs = "COMPLETED";
        Long qd = null;
        if (started != null) qd = JobProgress.diffMs(started, created);
        else if (failed && "QUEUED".equals(stage)) { qs = "FAILED"; qd = JobProgress.diffMs(first(failedAt, created), created); }
        else if (running) { qs = "IN_PROGRESS"; qd = JobProgress.diffMs(now, created); }
        stages.add(stage("QUEUED", "Queue & Pickup", qs, created, started, qd));

        // 2. Algolia
        Long sd = lng(job.get("search_duration_ms"));
        String ss;
        if (search != null) ss = "COMPLETED";
        else if ("SEARCH_DELETED".equals(stage)) {
            ss = failed ? "FAILED" : "IN_PROGRESS";
            if (sd == null && started != null) sd = JobProgress.diffMs(failEnd, started);
        } else if (started == null) ss = "PENDING";
        else ss = "COMPLETED".equals(status) ? "COMPLETED" : "PENDING";
        stages.add(stage("SEARCH_DELETED", "Algolia Search Sync", ss, started, search, sd));

        // 3. Recombee (sirf songs)
        Long rd = lng(job.get("recommendation_duration_ms"));
        String rs;
        if (!"SONG".equals(job.get("entity_type"))) rs = "SKIPPED";
        else if (rec != null) rs = "COMPLETED";
        else if ("RECOMMENDATION_DELETED".equals(stage)) {
            rs = failed ? "FAILED" : "IN_PROGRESS";
            if (rd == null && search != null) rd = JobProgress.diffMs(failEnd, search);
        } else if (search == null) rs = "PENDING";
        else rs = "COMPLETED".equals(status) ? "COMPLETED" : "PENDING";
        stages.add(stage("RECOMMENDATION_DELETED", "Recombee Indexing", rs, search, rec, rd));

        // 4. ImageKit
        Long id = lng(job.get("imagekit_duration_ms"));
        LocalDateTime iStart = first(rec, search);
        String is;
        if (ik != null) is = "COMPLETED";
        else if ("IMAGEKIT_DELETED".equals(stage)) {
            is = failed ? "FAILED" : "IN_PROGRESS";
            if (id == null && iStart != null) id = JobProgress.diffMs(failEnd, iStart);
        } else if (iStart == null) is = "PENDING";
        else is = "COMPLETED".equals(status) ? "COMPLETED" : "PENDING";
        stages.add(stage("IMAGEKIT_DELETED", "ImageKit CDN Media", is, iStart, ik, id));

        // 5. S3
        Long s3d = lng(job.get("s3_duration_ms"));
        String s3s;
        if (s3 != null) s3s = "COMPLETED";
        else if ("S3_DELETED".equals(stage)) {
            s3s = failed ? "FAILED" : "IN_PROGRESS";
            if (s3d == null && ik != null) s3d = JobProgress.diffMs(failEnd, ik);
        } else if (ik == null) s3s = "PENDING";
        else s3s = "COMPLETED".equals(status) ? "COMPLETED" : "PENDING";
        stages.add(stage("S3_DELETED", "S3 Audio & Video Prefix", s3s, ik, s3, s3d));

        // 6. Hard delete
        Long cd = lng(job.get("finalize_duration_ms"));
        String cs;
        if ("COMPLETED".equals(status)) cs = "COMPLETED";
        else if ("COMPLETED".equals(stage)) {
            cs = failed ? "FAILED" : "IN_PROGRESS";
            if (cd == null && s3 != null) cd = JobProgress.diffMs(failEnd, s3);
        } else cs = failed ? "FAILED" : "PENDING";
        stages.add(stage("COMPLETED", "Database Hard Delete", cs, first(s3, ik), completed, cd));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", job.get("id"));
        m.put("entityType", orEmpty(job.get("entity_type")));
        m.put("entityId", orEmpty(job.get("entity_id")));
        m.put("entityTitle", job.get("entity_title"));
        m.put("songKey", job.get("song_key"));
        m.put("imageKey", job.get("image_key"));
        m.put("coverImageKey", job.get("cover_image_key"));
        m.put("videoKey", job.get("video_key"));
        m.put("fullVideoKey", job.get("full_video_key"));
        m.put("status", status);
        m.put("currentStage", stage);
        m.put("attemptCount", job.get("attempt_count") == null ? 0 : job.get("attempt_count"));
        m.put("maxAttempts", job.get("max_attempts") == null ? 3 : job.get("max_attempts"));
        m.put("createdAt", AdminJson.iso(created));
        m.put("startedAt", AdminJson.iso(started));
        m.put("searchDeletedAt", AdminJson.iso(search));
        m.put("recommendationDeletedAt", AdminJson.iso(rec));
        m.put("imagekitDeletedAt", AdminJson.iso(ik));
        m.put("s3DeletedAt", AdminJson.iso(s3));
        m.put("completedAt", AdminJson.iso(completed));
        m.put("failedAt", AdminJson.iso(failedAt));
        m.put("failureReason", job.get("failure_reason"));
        m.put("searchDurationMs", lng(job.get("search_duration_ms")));
        m.put("recommendationDurationMs", lng(job.get("recommendation_duration_ms")));
        m.put("imagekitDurationMs", lng(job.get("imagekit_duration_ms")));
        m.put("s3DurationMs", lng(job.get("s3_duration_ms")));
        m.put("finalizeDurationMs", lng(job.get("finalize_duration_ms")));
        m.put("totalDurationMs", lng(job.get("total_duration_ms")));
        m.put("elapsedTotalMs", elapsed);
        m.put("currentStageElapsedMs", stageElapsed);
        m.put("stages", stages);
        return m;
    }

    private static Map<String, Object> stage(String name, String label, String status, LocalDateTime start,
                                             LocalDateTime end, Long ms) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stageName", name);
        m.put("label", label);
        m.put("status", status);
        m.put("startedAt", AdminJson.iso(start));
        m.put("completedAt", AdminJson.iso(end));
        m.put("durationMs", ms);
        m.put("formattedDuration", JobProgress.formatMs(ms));
        return m;
    }

    private static LocalDateTime t(Map<String, Object> job, String col) {
        return AdminJson.local(job.get(col));
    }

    private static Long lng(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    private static Object orEmpty(Object o) {
        return o == null ? "" : o;
    }

    @SafeVarargs
    private static <T> T first(T... values) {
        for (T v : values) if (v != null) return v;
        return null;
    }
}
