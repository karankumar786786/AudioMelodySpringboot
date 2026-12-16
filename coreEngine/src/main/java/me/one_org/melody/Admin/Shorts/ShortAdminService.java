package me.one_org.melody.Admin.Shorts;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.S3Files;

/**
 * Shorts ka admin kaam (Django short_service.py + shorts_views.py): upload URL, admin short banana, list,
 * edit, hide / unhide / delete, reports resolve, posting se ban, aur pipeline ke processed / failed callbacks.
 * Errors {"message": ...} shape me (Django ShortError jaisa).
 */
@Service
public class ShortAdminService {

    static final String RAW_PREFIX = "shorts-raw";
    static final int MAX_CAPTION = 300;
    static final List<String> CONTENT_TYPES = List.of("video/mp4", "video/quicktime");

    private static final String SELECT = "SELECT sh.*, s.title AS song_title FROM shorts sh LEFT JOIN songs s ON s.id = sh.song_id";

    private final JdbcClient jdbc;
    private final S3Files s3;
    private final Pipeline pipeline;

    public ShortAdminService(JdbcClient jdbc, S3Files s3, Pipeline pipeline) {
        this.jdbc = jdbc;
        this.s3 = s3;
        this.pipeline = pipeline;
    }

    static AdminApiException error(HttpStatus status, String message) {
        return new AdminApiException(status, Map.of("message", message));
    }

    public Map<String, Object> uploadUrl(String contentTypeRaw) {
        String ct = contentTypeRaw == null || contentTypeRaw.isBlank() ? "video/mp4" : contentTypeRaw.trim().toLowerCase();
        if (!CONTENT_TYPES.contains(ct)) throw error(HttpStatus.BAD_REQUEST, "Only MP4 or MOV videos can be uploaded");
        String key = RAW_PREFIX + "/" + UUID.randomUUID() + (ct.equals("video/quicktime") ? ".mov" : ".mp4");
        String url = s3.presignTempUpload(key);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("preSignedUrl", url);
        m.put("rawKey", key);
        m.put("uploadUrl", url);
        return m;
    }

    public Map<String, Object> list(String pageRaw, String sizeRaw, String statusRaw, String ownerRaw, String reported,
                                    String songIdRaw, String searchRaw) {
        int[] ps = page(pageRaw, sizeRaw);
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        String status = statusRaw == null ? "" : statusRaw.trim().toUpperCase();
        if (!status.isEmpty() && !status.equals("ALL")) {
            where.add("sh.status = :status");
            params.put("status", status);
        } else {
            where.add("sh.status <> 'DELETED'");
        }
        String owner = ownerRaw == null ? "" : ownerRaw.trim().toUpperCase();
        if (owner.equals("ADMIN") || owner.equals("LISTENER")) {
            where.add("sh.owner_type = :owner");
            params.put("owner", owner);
        }
        if ("1".equals(reported) || "true".equals(reported)) where.add("sh.reports_count > 0");
        String songId = songIdRaw == null ? "" : songIdRaw.trim();
        if (!songId.isEmpty()) {
            where.add("sh.song_id = :songId");
            params.put("songId", songId);
        }
        String search = searchRaw == null ? "" : searchRaw.trim();
        if (!search.isEmpty()) {
            where.add("(sh.caption ILIKE :q OR lower(sh.id) = lower(:exact) OR s.title ILIKE :q)");
            params.put("q", Body.like(search));
            params.put("exact", search);
        }
        String w = " WHERE " + String.join(" AND ", where);
        long total = jdbc.sql("SELECT count(*) FROM shorts sh LEFT JOIN songs s ON s.id = sh.song_id" + w)
                .params(params).query(Long.class).single();
        List<Map<String, Object>> rows = jdbc.sql(SELECT + w + " ORDER BY sh.created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", ps[1]).param("o", ps[0] * ps[1]).query().listOfRows();
        return AdminJson.page(rows.stream().map(ShortAdminService::json).toList(), ps[0], ps[1], meta("Shorts", total));
    }

    /** Admin short (PROCESSING) banao aur shorts/process bhejo. */
    public Map<String, Object> create(String adminId, Map<String, Object> data) {
        String rawKey = Body.str(data, "rawKey");
        if (rawKey == null || !rawKey.startsWith(RAW_PREFIX + "/")) {
            throw error(HttpStatus.BAD_REQUEST, "rawKey must come from the shorts upload URL");
        }
        String songId = Body.str(data, "songId");
        if (Body.truthy(songId)) requireSong(songId);
        String id = UUID.randomUUID().toString();
        jdbc.sql("""
                INSERT INTO shorts (id, owner_type, admin_id, song_id, caption, status, raw_key)
                VALUES (:id, 'ADMIN', :admin, :song, :caption, 'PROCESSING', :raw)
                """).param("id", id).param("admin", adminId).param("song", Body.truthy(songId) ? songId : null)
                .param("caption", caption(data.get("caption"))).param("raw", rawKey).update();
        pipeline.send("shorts/process", Map.of("shortId", id, "rawKey", rawKey), "short-" + id);
        return get(id);
    }

    public Map<String, Object> get(String id) {
        return jdbc.sql(SELECT + " WHERE sh.id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .map(ShortAdminService::json).orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Short not found"));
    }

    /** Sirf body me aaye fields (caption, songId). */
    public Map<String, Object> update(String id, Map<String, Object> data) {
        if (jdbc.sql("SELECT count(*) FROM shorts WHERE id = :id AND status <> 'DELETED'").param("id", id)
                .query(Long.class).single() == 0) {
            throw error(HttpStatus.NOT_FOUND, "Short not found");
        }
        Map<String, Object> set = new LinkedHashMap<>();
        if (data.containsKey("caption")) set.put("caption", caption(data.get("caption")));
        if (data.containsKey("songId")) {
            String songId = Body.str(data, "songId");
            if (Body.truthy(songId)) requireSong(songId);
            set.put("song_id", Body.truthy(songId) ? songId : null);
        }
        List<String> parts = new ArrayList<>();
        set.keySet().forEach(k -> parts.add(k + " = :" + k));
        parts.add("updated_at = now()");
        jdbc.sql("UPDATE shorts SET " + String.join(", ", parts) + " WHERE id = :id").params(set).param("id", id).update();
        return get(id);
    }

    public void delete(String id) {
        Map<String, Object> s = row(id);
        String status = (String) s.get("status");
        if ("UPLOADING".equals(status) || "PROCESSING".equals(status)) {
            pipeline.send("shorts/cancel", Map.of("shortId", id), null);
        }
        jdbc.sql("UPDATE shorts SET status = 'DELETED', updated_at = now() WHERE id = :id").param("id", id).update();
        pipeline.send("shorts/delete", rawKeyData(id, s.get("raw_key")), null);
    }

    public Map<String, Object> hide(String id, String reason) {
        Map<String, Object> s = row(id);
        String status = (String) s.get("status");
        if (!"READY".equals(status) && !"HIDDEN".equals(status)) {
            throw error(HttpStatus.CONFLICT, "Only published shorts can be hidden (status is " + status + ")");
        }
        String r = reason == null || reason.isEmpty() ? "Hidden by an admin" : reason;
        jdbc.sql("UPDATE shorts SET status = 'HIDDEN', hidden_reason = :r, updated_at = now() WHERE id = :id")
                .param("r", r.length() > 300 ? r.substring(0, 300) : r).param("id", id).update();
        return get(id);
    }

    /** Wapas dikhao; jin reports ki wajah se chhupa tha wo handled. */
    @Transactional
    public Map<String, Object> unhide(String id) {
        Map<String, Object> s = row(id);
        if (!"HIDDEN".equals(s.get("status"))) throw error(HttpStatus.CONFLICT, "Short is not hidden");
        String next = s.get("hls_key") != null && !String.valueOf(s.get("hls_key")).isEmpty() ? "READY" : "FAILED";
        jdbc.sql("UPDATE shorts SET status = :st, hidden_reason = NULL, updated_at = now() WHERE id = :id")
                .param("st", next).param("id", id).update();
        jdbc.sql("UPDATE short_reports SET resolved = true WHERE short_id = :id AND NOT resolved").param("id", id).update();
        return get(id);
    }

    public Map<String, Object> reports(String pageRaw, String sizeRaw, String resolved) {
        int[] ps = page(pageRaw, sizeRaw);
        String w = "1".equals(resolved) || "true".equals(resolved) ? "" : " WHERE NOT r.resolved";
        long total = jdbc.sql("SELECT count(*) FROM short_reports r" + w).query(Long.class).single();
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT r.*, sh.status AS short_status, sh.caption AS short_caption, sh.thumbnail_key, u.email AS reporter_email
                  FROM short_reports r JOIN shorts sh ON sh.id = r.short_id LEFT JOIN users u ON u.id = r.reporter_id""" + w
                        + " ORDER BY r.created_at DESC LIMIT :l OFFSET :o")
                .param("l", ps[1]).param("o", ps[0] * ps[1]).query().listOfRows();
        List<Map<String, Object>> content = rows.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.get("id"));
            m.put("shortId", r.get("short_id"));
            m.put("shortStatus", r.get("short_status"));
            m.put("shortCaption", r.get("short_caption"));
            m.put("thumbnailKey", r.get("thumbnail_key"));
            m.put("reporterId", r.get("reporter_id"));
            m.put("reporterEmail", r.get("reporter_email"));
            m.put("reason", r.get("reason"));
            m.put("note", r.get("note"));
            m.put("resolved", r.get("resolved"));
            m.put("createdAt", AdminJson.isoTz(r.get("created_at")));
            return m;
        }).toList();
        return AdminJson.page(content, ps[0], ps[1], meta("ShortReports", total));
    }

    /** action: hide (short chhupao + uski saari khuli reports band) ya dismiss (sirf ye report). */
    @Transactional
    public Map<String, Object> resolveReport(String reportIdRaw, String actionRaw) {
        long reportId;
        try {
            reportId = Long.parseLong(reportIdRaw);
        } catch (NumberFormatException e) {
            throw error(HttpStatus.BAD_REQUEST, "Invalid report id");
        }
        Map<String, Object> r = jdbc.sql("""
                SELECT r.*, sh.status AS short_status FROM short_reports r JOIN shorts sh ON sh.id = r.short_id WHERE r.id = :id
                """).param("id", reportId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Report not found"));
        String action = actionRaw == null ? "" : actionRaw.trim().toLowerCase();
        String shortId = (String) r.get("short_id");
        if (action.equals("hide")) {
            if ("READY".equals(r.get("short_status"))) hide(shortId, "Reported: " + String.valueOf(r.get("reason")).toLowerCase());
            jdbc.sql("UPDATE short_reports SET resolved = true WHERE short_id = :id AND NOT resolved").param("id", shortId).update();
        } else if (action.equals("dismiss")) {
            jdbc.sql("UPDATE short_reports SET resolved = true WHERE id = :id").param("id", reportId).update();
        } else {
            throw error(HttpStatus.BAD_REQUEST, "action must be 'hide' or 'dismiss'");
        }
        return Map.of("resolved", true);
    }

    /** days: null = ban hatao, 0 ya kam = hamesha (100 saal), warna utne din. */
    public Map<String, Object> ban(String userId, Object daysRaw, boolean lift) {
        OffsetDateTime until = null;
        if (!lift) {
            int days;
            try {
                days = daysRaw == null ? 7 : Body.intOrNull(daysRaw);
            } catch (RuntimeException e) {
                throw error(HttpStatus.BAD_REQUEST, "days must be a number");
            }
            until = OffsetDateTime.now(ZoneOffset.UTC).plusDays(days <= 0 ? 36500 : days);
        }
        if (jdbc.sql("UPDATE users SET shorts_banned_until = :u WHERE id = :id").param("u", until).param("id", userId).update() == 0) {
            throw error(HttpStatus.NOT_FOUND, "User not found");
        }
        Map<String, Object> m = new HashMap<>();
        m.put("userId", userId);
        m.put("bannedUntil", until == null ? null : AdminJson.isoTz(until));
        return m;
    }

    public Map<String, Object> summary() {
        Map<String, Object> c = jdbc.sql("""
                SELECT count(*) FILTER (WHERE status = 'READY') AS published, coalesce(sum(views_count), 0) AS views,
                       count(*) FILTER (WHERE owner_type = 'LISTENER') AS listeners,
                       count(*) FILTER (WHERE owner_type = 'ADMIN') AS official,
                       (SELECT count(*) FROM short_reports WHERE NOT resolved) AS open_reports
                  FROM shorts WHERE status <> 'DELETED'
                """).query().singleRow();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("published", num(c.get("published")));
        m.put("views", num(c.get("views")));
        m.put("openReports", num(c.get("open_reports")));
        m.put("listenerShorts", num(c.get("listeners")));
        m.put("officialShorts", num(c.get("official")));
        return m;
    }

    // ---- Pipeline callbacks ----

    /** Transcode ho gaya: READY (hidden tha to HIDDEN hi). Beech me delete hua to files hatao. */
    @Transactional
    public Map<String, Object> processed(String id, Map<String, Object> data) {
        if (data == null || !Body.truthy(data.get("hlsKey"))) throw error(HttpStatus.BAD_REQUEST, "hlsKey is required");
        Map<String, Object> s = jdbc.sql("SELECT * FROM shorts WHERE id = :id FOR UPDATE").param("id", id).query().listOfRows()
                .stream().findFirst().orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Short not found"));
        if ("DELETED".equals(s.get("status"))) {
            pipeline.send("shorts/delete", rawKeyData(id, s.get("raw_key")), null);
            return get(id);
        }
        jdbc.sql("""
                UPDATE shorts SET hls_key = :hls, thumbnail_key = :thumb, duration_ms = :d, width = :w, height = :h,
                       failure_reason = NULL, status = CASE WHEN status = 'HIDDEN' THEN 'HIDDEN' ELSE 'READY' END,
                       published_at = coalesce(published_at, now()), updated_at = now()
                 WHERE id = :id
                """).param("hls", Body.str(data, "hlsKey")).param("thumb", Body.str(data, "thumbnailKey"))
                .param("d", Body.intOrNull(data.get("durationMs"))).param("w", Body.intOrNull(data.get("width")))
                .param("h", Body.intOrNull(data.get("height"))).param("id", id).update();
        return get(id);
    }

    public Map<String, Object> failed(String id, Map<String, Object> data) {
        Map<String, Object> s = row(id);
        if (!"DELETED".equals(s.get("status"))) {
            String reason = data == null || data.get("reason") == null ? "Processing failed" : String.valueOf(data.get("reason"));
            jdbc.sql("UPDATE shorts SET status = 'FAILED', failure_reason = :r, updated_at = now() WHERE id = :id")
                    .param("r", reason.length() > 500 ? reason.substring(0, 500) : reason).param("id", id).update();
        }
        return Map.of("status", "FAILED");
    }

    // ---- helpers ----

    private void requireSong(String songId) {
        if (jdbc.sql("SELECT count(*) FROM songs WHERE id = :id").param("id", songId).query(Long.class).single() == 0) {
            throw error(HttpStatus.NOT_FOUND, "Song not found");
        }
    }

    private Map<String, Object> row(String id) {
        return jdbc.sql("SELECT * FROM shorts WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Short not found"));
    }

    private static Map<String, Object> rawKeyData(String id, Object rawKey) {
        Map<String, Object> m = new HashMap<>();
        m.put("shortId", id);
        m.put("rawKey", rawKey);
        return m;
    }

    /** Extra spaces hatao; 300 se lamba = 400; khaali = null. */
    static String caption(Object raw) {
        if (raw == null) return null;
        String text = String.join(" ", String.valueOf(raw).trim().split("\\s+")).trim();
        if (text.length() > MAX_CAPTION) throw error(HttpStatus.BAD_REQUEST, "Caption can be at most " + MAX_CAPTION + " characters");
        return text.isEmpty() ? null : text;
    }

    private static int[] page(String pageRaw, String sizeRaw) {
        try {
            return new int[] {Math.max(0, Body.intParam(pageRaw, 0)), Math.min(100, Math.max(1, Body.intParam(sizeRaw, 20)))};
        } catch (NumberFormatException e) {
            return new int[] {0, 20};
        }
    }

    private static Map<String, Object> meta(String entity, long total) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("entityName", entity);
        m.put("totalCount", total);
        m.put("activeCount", total);
        m.put("blockedCount", 0);
        m.put("deletedCount", 0);
        return m;
    }

    static Map<String, Object> json(Map<String, Object> s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.get("id"));
        m.put("ownerType", s.get("owner_type"));
        m.put("userId", s.get("user_id"));
        m.put("adminId", s.get("admin_id"));
        m.put("songId", s.get("song_id"));
        m.put("songTitle", s.get("song_id") == null ? null : s.get("song_title"));
        m.put("caption", s.get("caption"));
        m.put("status", s.get("status"));
        m.put("hlsKey", s.get("hls_key"));
        m.put("thumbnailKey", s.get("thumbnail_key"));
        m.put("durationMs", s.get("duration_ms"));
        m.put("width", s.get("width"));
        m.put("height", s.get("height"));
        m.put("likesCount", s.get("likes_count"));
        m.put("viewsCount", s.get("views_count"));
        m.put("reportsCount", s.get("reports_count"));
        m.put("failureReason", s.get("failure_reason"));
        m.put("hiddenReason", s.get("hidden_reason"));
        m.put("createdAt", AdminJson.isoTz(s.get("created_at")));
        m.put("publishedAt", AdminJson.isoTz(s.get("published_at")));
        return m;
    }

    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }
}
