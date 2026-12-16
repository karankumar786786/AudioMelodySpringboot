package me.one_org.melody.Admin.Jobs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.JobCleanup;
import me.one_org.melody.Admin.Common.JobProgress;
import me.one_org.melody.Admin.Common.UploadJobs;
import me.one_org.melody.Admin.Dashboard.PipelineQueueService;

/** /admin/jobs/* - upload jobs ka summary, list, detail, retry, recover media, delete (Django jobs/views.py). */
@Service
@Slf4j
public class JobAdminService {

    static final List<String> STAGES = List.of("QUEUED", "TRANSCODING", "RECOMMENDATION_INDEXING", "SEARCH_INDEXING",
            "FINALIZING", "COMPLETED", "FAILED");

    private final JdbcClient jdbc;
    private final PipelineQueueService queues;
    private final UploadJobs uploads;
    private final JobCleanup cleanup;
    private final Counters counters;

    public JobAdminService(JdbcClient jdbc, PipelineQueueService queues, UploadJobs uploads, JobCleanup cleanup,
                           Counters counters) {
        this.jdbc = jdbc;
        this.queues = queues;
        this.uploads = uploads;
        this.cleanup = cleanup;
        this.counters = counters;
    }

    public Map<String, Object> summary() {
        Map<String, Object> c = jdbc.sql("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE status = 'PROCESSING') AS processing,
                       count(*) FILTER (WHERE status = 'PENDING') AS pending,
                       count(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                       count(*) FILTER (WHERE status = 'FAILED') AS failed,
                       avg(transcoding_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_t,
                       avg(recommendation_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_r,
                       avg(search_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_s,
                       avg(finalize_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_f,
                       avg(total_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_all
                  FROM jobs
                """).query().singleRow();
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("totalJobs", num(c.get("total")));
        d.put("currentlyProcessing", num(c.get("processing")));
        d.put("pendingQueued", num(c.get("pending")));
        d.put("completed", num(c.get("completed")));
        d.put("failed", num(c.get("failed")));
        d.put("stageBreakdown", stageCounts("jobs", STAGES));
        d.put("avgTranscodingMs", avg(c.get("a_t")));
        d.put("avgRecommendationMs", avg(c.get("a_r")));
        d.put("avgSearchMs", avg(c.get("a_s")));
        d.put("avgFinalizeMs", avg(c.get("a_f")));
        d.put("avgTotalMs", avg(c.get("a_all")));
        d.put("queueBackpressure", queues.summary());
        return d;
    }

    public Map<String, Object> queues() {
        return queues.summary();
    }

    /** PENDING / PROCESSING jobs; page + size dono hon to paginated, warna list. */
    public Object active(String page, String size) {
        String sql = "FROM jobs WHERE status IN ('PENDING', 'PROCESSING')";
        if (page != null && size != null) {
            int p = Integer.parseInt(page);
            int s = Integer.parseInt(size);
            long total = jdbc.sql("SELECT count(*) " + sql).query(Long.class).single();
            List<Map<String, Object>> rows = jdbc.sql("SELECT * " + sql + " ORDER BY created_at DESC LIMIT :l OFFSET :o")
                    .param("l", s).param("o", p * s).query().listOfRows();
            return AdminJson.page(rows.stream().map(JobProgress::toDto).toList(), p, s, meta(total, false));
        }
        return jdbc.sql("SELECT * " + sql + " ORDER BY created_at DESC").query().listOfRows().stream()
                .map(JobProgress::toDto).toList();
    }

    public Map<String, Object> list(String status, String stage, String searchRaw, int page, int size) {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (status != null && !status.isBlank() && !status.equalsIgnoreCase("ALL")) {
            where.add("status = :status");
            params.put("status", status.toUpperCase());
        }
        if (stage != null && !stage.isBlank() && !stage.equalsIgnoreCase("ALL")) {
            where.add("current_stage = :stage");
            params.put("stage", stage.toUpperCase());
        }
        String search = searchRaw == null ? "" : searchRaw.trim();
        if (!search.isEmpty()) {
            where.add("(title ILIKE :q OR artist_name ILIKE :q OR id ILIKE :q OR song_id ILIKE :q)");
            params.put("q", Body.like(search));
        }
        String w = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        long total = jdbc.sql("SELECT count(*) FROM jobs" + w).params(params).query(Long.class).single();
        List<Map<String, Object>> rows = jdbc.sql("SELECT * FROM jobs" + w + " ORDER BY created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();
        return AdminJson.page(rows.stream().map(JobProgress::toDto).toList(), page, size, meta(total, true));
    }

    public Map<String, Object> detail(String id) {
        return JobProgress.toDto(row(id));
    }

    public void delete(String id) {
        cleanup.purge(row(id), true);
    }

    public record Result(HttpStatus status, Object body) {}

    public Result retry(String id) {
        row(id);
        if (!uploads.requeue(id)) return dispatchFailed(id, "Failed to dispatch retry event to Inngest orchestrator");
        return new Result(HttpStatus.OK, detail(id));
    }

    /** Nayi temp audio / video file (aur clip time) ke saath job dobara. */
    public Result recoverMedia(String id, Map<String, Object> data) {
        row(id);
        String tempSong = Body.trimmedOrNull(data, "tempSongKey");
        String tempVideo = Body.trimmedOrNull(data, "tempVideoKey");
        if (tempSong == null && tempVideo == null) {
            throw AdminApiException.badRequest("Either replacement tempSongKey or tempVideoKey must be provided");
        }
        Map<String, Object> set = new LinkedHashMap<>();
        if (tempSong != null) set.put("temp_song_key", tempSong);
        if (tempVideo != null) set.put("temp_video_key", tempVideo);
        if (data.get("clipStartMin") != null || data.get("clipStartSec") != null) set.put("clip_start_sec", Body.minSec(data, "clipStart"));
        if (data.get("clipEndMin") != null || data.get("clipEndSec") != null) set.put("clip_end_sec", Body.minSec(data, "clipEnd"));
        List<String> parts = new ArrayList<>();
        set.keySet().forEach(k -> parts.add(k + " = :" + k));
        jdbc.sql("UPDATE jobs SET " + String.join(", ", parts) + " WHERE id = :id").params(set).param("id", id).update();
        if (!uploads.requeue(id)) return dispatchFailed(id, "Failed to dispatch recovery event to Inngest orchestrator");
        return new Result(HttpStatus.OK, detail(id));
    }

    /** Saare FAILED jobs saaf (sirf Super Admin). Ek me error = warning, agla chalta hai. */
    public Map<String, Object> deleteAllFailed() {
        int count = 0;
        for (Map<String, Object> job : jdbc.sql("SELECT * FROM jobs WHERE status = 'FAILED'").query().listOfRows()) {
            try {
                cleanup.purge(job, false);
                count++;
            } catch (RuntimeException e) {
                log.warn("Could not delete failed job {}: {}", job.get("id"), e.getMessage());
            }
        }
        return Map.of("success", true, "deletedCount", count);
    }

    /** pagination_metadata ke saare counters DB se dobara gino (sirf Super Admin). */
    public Map<String, Object> syncMetadata() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("UsersEntity", recount("UsersEntity", "users", "ACTIVE", "BLOCKED", "DELETED"));
        out.put("SongsEntity", recount("SongsEntity", "songs", "ACTIVE", "BLOCKED", "DELETED"));
        out.put("ArtistsEntity", recount("ArtistsEntity", "artists", "ACTIVE", "BLOCKED", "DELETED"));
        out.put("PlaylistsEntity", recount("PlaylistsEntity", "playlists", "ACTIVE", "BLOCKED", "DELETED"));
        Map<String, Object> j = jdbc.sql("""
                SELECT count(*) AS t, count(*) FILTER (WHERE status IN ('PENDING', 'PROCESSING', 'QUEUED')) AS a,
                       count(*) FILTER (WHERE status = 'FAILED') AS b, count(*) FILTER (WHERE status = 'COMPLETED') AS d
                  FROM jobs""").query().singleRow();
        out.put("JobsEntity", counters.set("JobsEntity", num(j.get("t")), num(j.get("a")), num(j.get("b")), num(j.get("d"))));
        Map<String, Object> dj = jdbc.sql("""
                SELECT count(*) AS t, count(*) FILTER (WHERE status IN ('PENDING', 'IN_PROGRESS')) AS a,
                       count(*) FILTER (WHERE status = 'FAILED') AS b, count(*) FILTER (WHERE status = 'COMPLETED') AS d
                  FROM delete_jobs""").query().singleRow();
        out.put("DeleteJobsEntity", counters.set("DeleteJobsEntity", num(dj.get("t")), num(dj.get("a")), num(dj.get("b")), num(dj.get("d"))));

        // Har playlist ke songs (aur playlists.total_songs theek)
        for (Map<String, Object> pl : jdbc.sql("""
                SELECT p.id, p.total_songs, (SELECT count(*) FROM playlist_songs ps WHERE ps.playlist_id = p.id) AS c
                  FROM playlists p""").query().listOfRows()) {
            long c = num(pl.get("c"));
            if (pl.get("total_songs") == null || num(pl.get("total_songs")) != c) {
                jdbc.sql("UPDATE playlists SET total_songs = :c WHERE id = :id").param("c", c).param("id", pl.get("id")).update();
            }
            counters.set("PlaylistSongs_" + pl.get("id"), c, c, 0, 0);
        }
        // Har artist ke ACTIVE songs (naam same ya naam andar)
        for (Map<String, Object> a : jdbc.sql("""
                SELECT a.id, (SELECT count(*) FROM songs s WHERE s.status = 'ACTIVE'
                               AND (lower(s.artist_name) = lower(a.name)
                                    OR s.artist_name ILIKE '%' || replace(replace(replace(a.name, '\\', '\\\\'), '%', '\\%'), '_', '\\_') || '%')) AS c
                  FROM artists a""").query().listOfRows()) {
            long c = num(a.get("c"));
            counters.set("ArtistSongs_" + a.get("id"), c, c, 0, 0);
        }
        return out;
    }

    private Map<String, Object> recount(String entity, String table, String active, String blocked, String deleted) {
        Map<String, Object> r = jdbc.sql("SELECT count(*) AS t, count(*) FILTER (WHERE status = '" + active + "') AS a,"
                + " count(*) FILTER (WHERE status = '" + blocked + "') AS b, count(*) FILTER (WHERE status = '" + deleted
                + "') AS d FROM " + table).query().singleRow();
        return counters.set(entity, num(r.get("t")), num(r.get("a")), num(r.get("b")), num(r.get("d")));
    }

    private Result dispatchFailed(String id, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", message);
        body.put("job", detail(id));
        return new Result(HttpStatus.BAD_GATEWAY, body);
    }

    Map<String, Long> stageCounts(String table, List<String> stages) {
        Map<String, Long> found = new LinkedHashMap<>();
        jdbc.sql("SELECT current_stage, count(*) AS c FROM " + table + " GROUP BY current_stage").query().listOfRows()
                .forEach(r -> found.put((String) r.get("current_stage"), num(r.get("c"))));
        Map<String, Long> out = new LinkedHashMap<>();
        for (String s : stages) out.put(s, found.getOrDefault(s, 0L));
        return out;
    }

    static Map<String, Object> meta(long total, boolean withDeleted) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalCount", total);
        m.put("activeCount", total);
        m.put("blockedCount", 0);
        if (withDeleted) m.put("deletedCount", 0);
        return m;
    }

    private Map<String, Object> row(String id) {
        return jdbc.sql("SELECT * FROM jobs WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(AdminApiException::notFound);
    }

    static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }

    static double avg(Object o) {
        return o == null ? 0.0 : ((Number) o).doubleValue();
    }
}
