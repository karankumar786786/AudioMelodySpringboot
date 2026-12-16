package me.one_org.melody.Admin.Webhooks;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.JobCleanup;

/**
 * Delete chain ke callbacks (/webhook/delete/{type}/{id}/*), Django jaisa:
 * delete-search -> delete-recommendation -> delete-imagekit -> delete-s3 -> hard-delete (ya failed).
 * DeleteJob deleteJobId se milta hai, warna entity ka sabse naya. Na mile tab bhi asli safai chalti hai.
 */
@Service
public class DeleteWebhookService {

    private final JdbcClient jdbc;
    private final Counters counters;
    private final EngineSync engines;
    private final ImageKit imageKit;
    private final JobCleanup cleanup;

    public DeleteWebhookService(JdbcClient jdbc, Counters counters, EngineSync engines, ImageKit imageKit, JobCleanup cleanup) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.engines = engines;
        this.imageKit = imageKit;
        this.cleanup = cleanup;
    }

    public void deleteSearch(String type, String entityId, String deleteJobId) {
        Map<String, Object> job = find(type, entityId, deleteJobId);
        if (job != null) {
            LocalDateTime now = now();
            Map<String, Object> set = new LinkedHashMap<>();
            if ("PENDING".equals(job.get("status"))) {
                set.put("status", "IN_PROGRESS");
                counters.transitionDeleteJob("PENDING", "IN_PROGRESS");
            }
            if (job.get("started_at") == null) set.put("started_at", now);
            set.put("current_stage", "SEARCH_DELETED");
            set.put("search_deleted_at", now);
            LocalDateTime created = AdminJson.local(job.get("created_at"));
            if (created != null) set.put("search_duration_ms", ms(now, created));
            update((String) job.get("id"), set);
        }
        engines.removeFromSearch(entityId);
    }

    public void deleteRecommendation(String type, String entityId, String deleteJobId) {
        stage(type, entityId, deleteJobId, "RECOMMENDATION_DELETED", "recommendation_deleted_at",
                "recommendation_duration_ms", "search_deleted_at");
        if ("SONG".equalsIgnoreCase(type)) engines.removeSong(entityId);
    }

    public void deleteImageKit(String type, String entityId, String deleteJobId) {
        stage(type, entityId, deleteJobId, "IMAGEKIT_DELETED", "imagekit_deleted_at", "imagekit_duration_ms",
                "recommendation_deleted_at", "search_deleted_at");
        switch (type.toUpperCase()) {
            case "SONG" -> one("SELECT image_key, video_key FROM songs WHERE id = :id", entityId)
                    .ifPresent(r -> { imageKit.delete((String) r.get("image_key")); imageKit.delete((String) r.get("video_key")); });
            case "PLAYLIST" -> one("SELECT cover_image_key, video_key FROM playlists WHERE id = :id", entityId)
                    .ifPresent(r -> { imageKit.delete((String) r.get("cover_image_key")); imageKit.delete((String) r.get("video_key")); });
            case "ARTIST" -> one("SELECT cover_image_key FROM artists WHERE id = :id", entityId)
                    .ifPresent(r -> imageKit.delete((String) r.get("cover_image_key")));
            default -> { }
        }
    }

    /** S3 files pipeline khud hatati hai; yahan sirf record. */
    public void deleteS3(String type, String entityId, String deleteJobId) {
        stage(type, entityId, deleteJobId, "S3_DELETED", "s3_deleted_at", "s3_duration_ms", "imagekit_deleted_at");
    }

    /** Aakhri step: DB se row hatao (counters ke saath), DeleteJob COMPLETED. */
    public void hardDelete(String type, String entityId, String deleteJobId) {
        Map<String, Object> job = find(type, entityId, deleteJobId);
        switch (type.toUpperCase()) {
            case "SONG" -> {
                String jobId = one("SELECT job_id FROM songs WHERE id = :id", entityId).map(r -> (String) r.get("job_id")).orElse(null);
                boolean existed = jobId != null || one("SELECT id FROM songs WHERE id = :id", entityId).isPresent();
                if (existed) {
                    cleanup.removeSongRow(entityId, true);
                    List<Map<String, Object>> jobs = new ArrayList<>(jdbc.sql(
                            "SELECT id, status FROM jobs WHERE song_id = :sid OR id = :jid")
                            .param("sid", entityId).param("jid", jobId == null ? "" : jobId).query().listOfRows());
                    for (Map<String, Object> j : jobs) {
                        jdbc.sql("DELETE FROM jobs WHERE id = :id").param("id", j.get("id")).update();
                        counters.decrement("JobsEntity", (String) j.get("status"));
                    }
                }
            }
            case "PLAYLIST" -> one("SELECT status FROM playlists WHERE id = :id", entityId).ifPresent(r -> {
                jdbc.sql("DELETE FROM playlist_songs WHERE playlist_id = :id").param("id", entityId).update();
                jdbc.sql("DELETE FROM playlists WHERE id = :id").param("id", entityId).update();
                counters.decrement("PlaylistsEntity", status(r));
                dropCounter("PlaylistSongs_" + entityId);
                engines.evict("playlists", entityId);
                engines.clear("playlist_lists");
            });
            case "ARTIST" -> one("SELECT status FROM artists WHERE id = :id", entityId).ifPresent(r -> {
                jdbc.sql("DELETE FROM artists WHERE id = :id").param("id", entityId).update();
                counters.decrement("ArtistsEntity", status(r));
                dropCounter("ArtistSongs_" + entityId);
                engines.evict("artists", entityId);
                engines.clear("artist_lists");
            });
            default -> { }
        }
        if (job != null) {
            LocalDateTime now = now();
            Map<String, Object> set = new LinkedHashMap<>();
            set.put("status", "COMPLETED");
            set.put("current_stage", "COMPLETED");
            set.put("completed_at", now);
            LocalDateTime prev = first(AdminJson.local(job.get("s3_deleted_at")), AdminJson.local(job.get("imagekit_deleted_at")),
                    AdminJson.local(job.get("created_at")));
            if (prev != null) set.put("finalize_duration_ms", ms(now, prev));
            LocalDateTime created = AdminJson.local(job.get("created_at"));
            if (created != null) set.put("total_duration_ms", ms(now, created));
            update((String) job.get("id"), set);
            counters.transitionDeleteJob((String) job.get("status"), "COMPLETED");
        }
    }

    public void failed(String type, String entityId, String deleteJobId, Map<String, Object> body) {
        Map<String, Object> job = find(type, entityId, deleteJobId);
        if (job == null) return;
        Object reason = body == null || body.isEmpty() ? null : body.get("reason");
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("status", "FAILED");
        set.put("current_stage", "FAILED");
        set.put("failed_at", now);
        set.put("failure_reason", reason == null ? "Cascade delete failed" : String.valueOf(reason));
        LocalDateTime created = AdminJson.local(job.get("created_at"));
        if (created != null) set.put("total_duration_ms", ms(now, created));
        update((String) job.get("id"), set);
        counters.transitionDeleteJob((String) job.get("status"), "FAILED");
    }

    /** Ek stage ka record: stage, uska time, aur pichle stage se kitna laga. */
    private void stage(String type, String entityId, String deleteJobId, String stage, String atCol, String durationCol,
                       String... previousCols) {
        Map<String, Object> job = find(type, entityId, deleteJobId);
        if (job == null) return;
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("current_stage", stage);
        set.put(atCol, now);
        LocalDateTime prev = null;
        for (String c : previousCols) {
            prev = AdminJson.local(job.get(c));
            if (prev != null) break;
        }
        if (prev == null) prev = AdminJson.local(job.get("created_at"));
        if (prev != null) set.put(durationCol, ms(now, prev));
        update((String) job.get("id"), set);
    }

    Map<String, Object> find(String type, String entityId, String deleteJobId) {
        if (deleteJobId != null && !deleteJobId.isBlank()) {
            return jdbc.sql("SELECT * FROM delete_jobs WHERE id = :id").param("id", deleteJobId.trim()).query()
                    .listOfRows().stream().findFirst().orElse(null);
        }
        return jdbc.sql("""
                SELECT * FROM delete_jobs WHERE entity_type = :t AND entity_id = :e ORDER BY created_at DESC LIMIT 1
                """).param("t", type.toUpperCase()).param("e", entityId).query().listOfRows().stream().findFirst().orElse(null);
    }

    private void dropCounter(String entity) {
        jdbc.sql("DELETE FROM pagination_metadata WHERE entity_name = :e").param("e", entity).update();
        counters.evict(entity);
    }

    private java.util.Optional<Map<String, Object>> one(String sql, String id) {
        return jdbc.sql(sql).param("id", id).query().listOfRows().stream().findFirst();
    }

    private void update(String id, Map<String, Object> set) {
        List<String> parts = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        int i = 0;
        for (Map.Entry<String, Object> e : set.entrySet()) {
            String p = "v" + i++;
            parts.add(e.getKey() + " = :" + p);
            params.put(p, e.getValue());
        }
        parts.add("updated_at = CURRENT_TIMESTAMP");
        jdbc.sql("UPDATE delete_jobs SET " + String.join(", ", parts) + " WHERE id = :id").params(params).param("id", id).update();
    }

    private static String status(Map<String, Object> r) {
        return r.get("status") == null ? "ACTIVE" : (String) r.get("status");
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private static long ms(LocalDateTime to, LocalDateTime from) {
        return Duration.between(from, to).toMillis();
    }

    @SafeVarargs
    private static <T> T first(T... v) {
        for (T t : v) if (t != null) return t;
        return null;
    }
}
