package me.one_org.melody.Admin.Jobs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.DeleteJobProgress;
import me.one_org.melody.Admin.Common.Pipeline;

/** /admin/delete-jobs/* - delete chain ke jobs: summary, list, detail, record hatana, retry. */
@Service
public class DeleteJobAdminService {

    static final List<String> STAGES = List.of("QUEUED", "SEARCH_DELETED", "RECOMMENDATION_DELETED", "IMAGEKIT_DELETED",
            "S3_DELETED", "COMPLETED", "FAILED");

    private final JdbcClient jdbc;
    private final Counters counters;
    private final Pipeline pipeline;
    private final JobAdminService jobs;

    public DeleteJobAdminService(JdbcClient jdbc, Counters counters, Pipeline pipeline, JobAdminService jobs) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.pipeline = pipeline;
        this.jobs = jobs;
    }

    public Map<String, Object> summary() {
        Map<String, Object> c = jdbc.sql("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE status = 'IN_PROGRESS') AS processing,
                       count(*) FILTER (WHERE status = 'PENDING') AS pending,
                       count(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                       count(*) FILTER (WHERE status = 'FAILED') AS failed,
                       avg(search_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_s,
                       avg(recommendation_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_r,
                       avg(imagekit_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_i,
                       avg(s3_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_3,
                       avg(finalize_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_f,
                       avg(total_duration_ms) FILTER (WHERE status = 'COMPLETED') AS a_all
                  FROM delete_jobs
                """).query().singleRow();
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("totalJobs", JobAdminService.num(c.get("total")));
        d.put("currentlyProcessing", JobAdminService.num(c.get("processing")));
        d.put("pendingQueued", JobAdminService.num(c.get("pending")));
        d.put("completed", JobAdminService.num(c.get("completed")));
        d.put("failed", JobAdminService.num(c.get("failed")));
        d.put("stageBreakdown", jobs.stageCounts("delete_jobs", STAGES));
        d.put("avgSearchMs", JobAdminService.avg(c.get("a_s")));
        d.put("avgRecommendationMs", JobAdminService.avg(c.get("a_r")));
        d.put("avgImageKitMs", JobAdminService.avg(c.get("a_i")));
        d.put("avgS3Ms", JobAdminService.avg(c.get("a_3")));
        d.put("avgFinalizeMs", JobAdminService.avg(c.get("a_f")));
        d.put("avgTotalMs", JobAdminService.avg(c.get("a_all")));
        d.put("deleteQueueDepth", 0);
        return d;
    }

    public Object active(String page, String size) {
        String sql = "FROM delete_jobs WHERE status IN ('PENDING', 'IN_PROGRESS')";
        if (page != null && size != null) {
            int p = Integer.parseInt(page);
            int s = Integer.parseInt(size);
            long total = jdbc.sql("SELECT count(*) " + sql).query(Long.class).single();
            List<Map<String, Object>> rows = jdbc.sql("SELECT * " + sql + " ORDER BY created_at DESC LIMIT :l OFFSET :o")
                    .param("l", s).param("o", p * s).query().listOfRows();
            return AdminJson.page(rows.stream().map(DeleteJobProgress::toDto).toList(), p, s, JobAdminService.meta(total, false));
        }
        return jdbc.sql("SELECT * " + sql + " ORDER BY created_at DESC").query().listOfRows().stream()
                .map(DeleteJobProgress::toDto).toList();
    }

    public Map<String, Object> list(String status, String stage, String entityType, String searchRaw, int page, int size) {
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
        if (entityType != null && !entityType.isBlank() && !entityType.equalsIgnoreCase("ALL")) {
            where.add("entity_type = :type");
            params.put("type", entityType.toUpperCase());
        }
        String search = searchRaw == null ? "" : searchRaw.trim();
        if (!search.isEmpty()) {
            where.add("(entity_title ILIKE :q OR entity_id ILIKE :q OR id ILIKE :q)");
            params.put("q", Body.like(search));
        }
        String w = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        long total = jdbc.sql("SELECT count(*) FROM delete_jobs" + w).params(params).query(Long.class).single();
        List<Map<String, Object>> rows = jdbc.sql("SELECT * FROM delete_jobs" + w + " ORDER BY created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();
        return AdminJson.page(rows.stream().map(DeleteJobProgress::toDto).toList(), page, size, JobAdminService.meta(total, true));
    }

    public Map<String, Object> detail(String id) {
        return DeleteJobProgress.toDto(row(id));
    }

    /** Sirf record aur counter hatao (asli entity ko kuch nahi hota). */
    public void delete(String id) {
        Map<String, Object> job = row(id);
        counters.decrement("DeleteJobsEntity", (String) job.get("status"));
        jdbc.sql("DELETE FROM delete_jobs WHERE id = :id").param("id", id).update();
    }

    /** Job ki keys se delete chain dobara chalao. */
    public Map<String, Object> retry(String id) {
        Map<String, Object> job = row(id);
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("deleteJobId", id);
        entity.put("entityType", job.get("entity_type"));
        entity.put("entityId", job.get("entity_id"));
        entity.put("entityTitle", job.get("entity_title"));
        entity.put("songKey", job.get("song_key"));
        entity.put("imageKey", job.get("image_key"));
        entity.put("coverImageKey", job.get("cover_image_key"));
        entity.put("videoKey", job.get("video_key"));
        entity.put("fullVideoKey", job.get("full_video_key"));
        pipeline.startDelete(entity);
        return detail(id);
    }

    private Map<String, Object> row(String id) {
        return jdbc.sql("SELECT * FROM delete_jobs WHERE id = :id").param("id", id).query().listOfRows().stream()
                .findFirst().orElseThrow(AdminApiException::notFound);
    }
}
