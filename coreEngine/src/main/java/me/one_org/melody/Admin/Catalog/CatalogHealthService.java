package me.one_org.melody.Admin.Catalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.CatalogHealth;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.UploadJobs;

/** /admin/catalog/health: kin songs me kami hai (genre, cover, audio features, lyrics, index), aur unhe theek karna. */
@Service
public class CatalogHealthService {

    static final int MAX_BULK = 200;

    private final JdbcClient jdbc;
    private final EngineSync engines;
    private final UploadJobs uploads;

    public CatalogHealthService(JdbcClient jdbc, EngineSync engines, UploadJobs uploads) {
        this.jdbc = jdbc;
        this.engines = engines;
        this.uploads = uploads;
    }

    /** Summary + problem wale songs. issue = comma list, match = any|all, status = ACTIVE|INACTIVE|ALL. */
    public Map<String, Object> health(String pageRaw, String sizeRaw, String issueRaw, String matchRaw,
                                      String statusRaw, String searchRaw) {
        int page;
        int size;
        try {
            page = Math.max(0, Body.intParam(pageRaw, 0));
            size = Math.min(100, Math.max(1, Body.intParam(sizeRaw, 20)));
        } catch (NumberFormatException e) {
            throw AdminApiException.badRequest("page and size must be integers");
        }
        List<String> issues = parseIssues(issueRaw);
        String match = matchRaw == null || matchRaw.isBlank() ? "any" : matchRaw.toLowerCase();
        if (!match.equals("any") && !match.equals("all")) throw AdminApiException.badRequest("match must be 'any' or 'all'");
        String status = statusRaw == null || statusRaw.isBlank() ? "ACTIVE" : statusRaw.trim().toUpperCase();
        String search = searchRaw == null ? "" : searchRaw.trim();

        Map<String, Object> params = new LinkedHashMap<>();
        String base = "FROM songs s";
        String baseWhere = "";
        if (!status.equals("ALL")) {
            baseWhere = " WHERE s.status = :status";
            params.put("status", status);
        }

        // Har issue ki ginti ek hi query me
        StringBuilder agg = new StringBuilder("SELECT count(*) AS total, count(*) FILTER (WHERE ")
                .append(CatalogHealth.anyIssue()).append(") AS any_issue");
        int i = 0;
        for (String cond : CatalogHealth.CONDITIONS.values()) {
            agg.append(", count(*) FILTER (WHERE ").append(cond).append(") AS c").append(i++);
        }
        Map<String, Object> counts = jdbc.sql(agg + " " + base + baseWhere).params(params).query().singleRow();
        Map<String, Object> summary = new LinkedHashMap<>();
        i = 0;
        for (String key : CatalogHealth.CONDITIONS.keySet()) summary.put(key, num(counts.get("c" + i++)));
        summary.put("songsWithIssues", num(counts.get("any_issue")));
        summary.put("totalSongs", num(counts.get("total")));

        List<String> selected = issues.isEmpty() ? CatalogHealth.ISSUES : issues;
        String joiner = match.equals("all") && !issues.isEmpty() ? " AND " : " OR ";
        List<String> conds = selected.stream().map(CatalogHealth.CONDITIONS::get).toList();
        String where = (baseWhere.isEmpty() ? " WHERE " : baseWhere + " AND ") + "(" + String.join(joiner, conds) + ")";
        if (!search.isEmpty()) {
            where += " AND (s.title ILIKE :q OR s.artist_name ILIKE :q OR s.album ILIKE :q)";
            params.put("q", Body.like(search));
        }
        long total = jdbc.sql("SELECT count(*) " + base + where).params(params).query(Long.class).single();

        // Har row ke issues bhi SQL se (notIndexed ke liye jobs dekhna padta hai)
        StringBuilder flags = new StringBuilder();
        for (Map.Entry<String, String> e : CatalogHealth.CONDITIONS.entrySet()) {
            flags.append(", ").append(e.getValue()).append(" AS \"").append(e.getKey()).append('"');
        }
        List<Map<String, Object>> rows = jdbc.sql("SELECT s.*" + flags + " " + base + where
                        + " ORDER BY s.created_at DESC, s.id LIMIT :limit OFFSET :offset")
                .params(params).param("limit", size).param("offset", page * size).query().listOfRows();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("summary", summary);
        out.put("issues", CatalogHealth.ISSUES);
        out.put("content", rows.stream().map(CatalogHealthService::song).toList());
        out.put("page", page);
        out.put("size", size);
        out.put("totalElements", total);
        out.put("totalPages", (total + size - 1) / size);
        return out;
    }

    /** Chune hue ACTIVE songs Algolia / Recombee me dobara bhejo; kamyab ho to unke COMPLETED jobs "saved" mark. */
    public HttpResult resync(Map<String, Object> body) {
        List<String> ids = songIds(body);
        Object t = body.get("targets");
        List<String> targets = t == null ? List.of("algolia", "recombee") : asStrings(t);
        if (targets == null || targets.isEmpty() || !List.of("algolia", "recombee").containsAll(targets)) {
            throw AdminApiException.badRequest("targets must be a subset of ['algolia', 'recombee']");
        }
        List<String> found = jdbc.sql("SELECT id FROM songs WHERE status = 'ACTIVE' AND id IN (:ids)").param("ids", ids)
                .query(String.class).list();
        List<Map<String, Object>> skipped = new ArrayList<>();
        for (String id : ids) {
            if (!found.contains(id)) skipped.add(Map.of("songId", id, "reason", "not found or not ACTIVE"));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requested", ids.size());
        result.put("skipped", skipped);
        result.put("algolia", null);
        result.put("recombee", null);
        if (found.isEmpty()) return new HttpResult(HttpStatus.OK, result);

        EngineSync.PushResult pushed = engines.pushSongs(found, targets.contains("algolia"), targets.contains("recombee"));
        result.put("algolia", pushed.algolia());
        result.put("recombee", pushed.recombee());
        String jobs = "FROM jobs WHERE status = 'COMPLETED' AND (song_id IN (:ids)"
                + " OR id IN (SELECT job_id FROM songs WHERE id IN (:ids)))";
        if (pushed.algolia() != null && pushed.algolia() == found.size()) {
            jdbc.sql("UPDATE jobs SET saved_in_search = true WHERE id IN (SELECT id " + jobs + ")").param("ids", found).update();
        }
        if (pushed.recombee() != null && pushed.recombee() == found.size()) {
            jdbc.sql("UPDATE jobs SET saved_in_recommendation = true WHERE id IN (SELECT id " + jobs + ")")
                    .param("ids", found).update();
        }
        if (!pushed.errors().isEmpty()) {
            result.put("errors", pushed.errors());
            return new HttpResult(HttpStatus.BAD_GATEWAY, result);
        }
        return new HttpResult(HttpStatus.OK, result);
    }

    /** Har song ka sabse naya job FAILED ho to dobara chalao; COMPLETED jobs ki temp files ja chuki hain -> skip. */
    public Map<String, Object> reprocess(Map<String, Object> body) {
        List<String> ids = songIds(body);
        Map<String, String> songJob = new LinkedHashMap<>();
        jdbc.sql("SELECT id, job_id FROM songs WHERE id IN (:ids)").param("ids", ids).query()
                .listOfRows().forEach(r -> songJob.put((String) r.get("id"), (String) r.get("job_id")));

        List<Map<String, Object>> jobs = songJob.isEmpty() ? List.of() : jdbc.sql("""
                SELECT id, song_id, status FROM jobs
                 WHERE song_id IN (:ids) OR id IN (SELECT job_id FROM songs WHERE id IN (:ids))
                 ORDER BY created_at DESC
                """).param("ids", new ArrayList<>(songJob.keySet())).query().listOfRows();

        List<Map<String, Object>> queued = new ArrayList<>();
        List<Map<String, Object>> skipped = new ArrayList<>();
        for (String id : ids) {
            if (!songJob.containsKey(id)) {
                skipped.add(Map.of("songId", id, "reason", "song not found"));
                continue;
            }
            Map<String, Object> job = jobs.stream()
                    .filter(j -> id.equals(j.get("song_id")) || j.get("id").equals(songJob.get(id)))
                    .findFirst().orElse(null);
            if (job == null) {
                skipped.add(Map.of("songId", id, "reason", "no ingestion job"));
            } else if (!"FAILED".equals(job.get("status"))) {
                skipped.add(Map.of("songId", id, "jobId", job.get("id"),
                        "reason", "latest job is " + job.get("status") + "; upload new media via Reprocess audio instead"));
            } else if (uploads.requeue((String) job.get("id"))) {
                queued.add(Map.of("songId", id, "jobId", job.get("id")));
            } else {
                skipped.add(Map.of("songId", id, "jobId", job.get("id"), "reason", "failed to dispatch to Inngest"));
            }
        }
        return Map.of("queued", queued, "skipped", skipped);
    }

    public record HttpResult(HttpStatus status, Map<String, Object> body) {}

    static List<String> parseIssues(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        List<String> keys = new ArrayList<>();
        for (String k : raw.split(",")) if (!k.trim().isEmpty()) keys.add(k.trim());
        List<String> unknown = keys.stream().filter(k -> !CatalogHealth.CONDITIONS.containsKey(k)).toList();
        if (!unknown.isEmpty()) {
            throw AdminApiException.badRequest("Unknown issue(s): " + String.join(", ", unknown)
                    + ". Valid: " + String.join(", ", CatalogHealth.ISSUES));
        }
        return keys;
    }

    /** songIds: khaali nahi, duplicate hatao (order wahi), 200 se zyada nahi. */
    static List<String> songIds(Map<String, Object> body) {
        Object raw = body == null ? null : body.get("songIds");
        if (!(raw instanceof List<?> list) || list.isEmpty()) throw AdminApiException.badRequest("songIds must be a non-empty list");
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Object o : list) {
            String s = String.valueOf(o).trim();
            if (!s.isEmpty()) ids.add(s);
        }
        if (ids.isEmpty()) throw AdminApiException.badRequest("songIds must be a non-empty list");
        if (ids.size() > MAX_BULK) throw AdminApiException.badRequest("At most " + MAX_BULK + " songs per request");
        return new ArrayList<>(ids);
    }

    private static List<String> asStrings(Object o) {
        if (!(o instanceof List<?> l)) return null;
        return l.stream().map(String::valueOf).toList();
    }

    /** CatalogHealthSongSerializer. */
    private static Map<String, Object> song(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id"));
        m.put("title", r.get("title"));
        m.put("artistName", r.get("artist_name"));
        m.put("album", r.get("album"));
        m.put("genre", r.get("genre"));
        m.put("language", r.get("language"));
        m.put("imageKey", r.get("image_key"));
        m.put("lrclibId", r.get("lrclib_id"));
        m.put("jobId", r.get("job_id"));
        m.put("status", r.get("status"));
        m.put("createdAt", AdminJson.seconds(r.get("created_at")));
        List<String> issues = new ArrayList<>();
        for (String k : CatalogHealth.ISSUES) if (Boolean.TRUE.equals(r.get(k)) || Boolean.TRUE.equals(r.get(k.toLowerCase()))) issues.add(k);
        m.put("issues", issues);
        return m;
    }

    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }
}
