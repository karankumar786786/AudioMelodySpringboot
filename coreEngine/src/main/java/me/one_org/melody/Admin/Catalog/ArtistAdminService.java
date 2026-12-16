package me.one_org.melody.Admin.Catalog;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.Pipeline;

/** /admin/artist/* - artists ki list (followers / songs ginti ke saath), banana, badlana, soft delete, unke songs. */
@Service
public class ArtistAdminService {

    /** Har artist ke followers aur uske naam wale gaane (Django annotation jaisa). */
    private static final String SELECT = """
            SELECT a.*, coalesce((SELECT followers_count FROM artist_metadata m WHERE m.artist_id = a.id LIMIT 1), 0) AS followers_total,
                   (SELECT count(*) FROM songs s WHERE s.artist_name ILIKE '%' || replace(replace(replace(a.name, '\\', '\\\\'), '%', '\\%'), '_', '\\_') || '%') AS songs_total
              FROM artists a""";

    private final JdbcClient jdbc;
    private final Counters counters;
    private final EngineSync engines;
    private final ImageKit imageKit;
    private final Pipeline pipeline;

    public ArtistAdminService(JdbcClient jdbc, Counters counters, EngineSync engines, ImageKit imageKit, Pipeline pipeline) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.engines = engines;
        this.imageKit = imageKit;
        this.pipeline = pipeline;
    }

    public Map<String, Object> list(int page, int size, String searchRaw, String statusRaw, String sort) {
        String search = searchRaw == null ? "" : searchRaw.trim();
        String status = statusRaw == null ? "" : statusRaw.trim();
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (!status.isEmpty() && !status.equalsIgnoreCase("ALL")) {
            where.add("a.status = :status");
            params.put("status", status.toUpperCase());
        } else if (status.isEmpty()) {
            where.add("a.status = 'ACTIVE'");
        }
        if (!search.isEmpty()) {
            where.add("(a.name ILIKE :q OR a.about ILIKE :q)");
            params.put("q", Body.like(search));
        }
        String w = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        String order = "followers".equalsIgnoreCase(sort == null ? "" : sort.trim())
                ? " ORDER BY followers_total DESC, a.name" : " ORDER BY a.created_at DESC";
        List<Map<String, Object>> rows = jdbc.sql(SELECT + w + order + " LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();

        boolean hasFilters = !search.isEmpty() || (!status.isEmpty() && !status.equalsIgnoreCase("ACTIVE"));
        Map<String, Object> meta = counters.meta("ArtistsEntity");
        long stored = meta == null ? 0 : ((Number) meta.get("totalCount")).longValue();
        long total = hasFilters || stored <= 0
                ? jdbc.sql("SELECT count(*) FROM artists a" + w).params(params).query(Long.class).single() : stored;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", meta == null ? "ArtistsEntity" : meta.get("id"));
        m.put("entityName", "ArtistsEntity");
        m.put("totalCount", total);
        m.put("activeCount", meta == null ? total : meta.get("activeCount"));
        m.put("blockedCount", 0);
        m.put("deletedCount", meta == null ? 0 : meta.get("deletedCount"));
        return AdminJson.page(rows.stream().map(ArtistAdminService::json).toList(), page, size, m);
    }

    public Map<String, Object> create(Map<String, Object> data) {
        String name = Body.trimmed(data, "name");
        if (name.isEmpty()) throw AdminApiException.badRequest("Artist name is required");
        String id = UUID.randomUUID().toString();
        jdbc.sql("""
                INSERT INTO artists (id, name, about, cover_image_key, dob, status, created_at)
                VALUES (:id, :name, :about, :cover, :dob, 'ACTIVE', CURRENT_TIMESTAMP)
                """).param("id", id).param("name", name).param("about", Body.str(data, "about"))
                .param("cover", Body.str(data, "coverImageKey")).param("dob", dob(data.get("dob"))).update();
        counters.increment("ArtistsEntity", "ACTIVE");
        counters.set("ArtistSongs_" + id, 0, 0, 0, 0);
        engines.artist(id);
        return plain(id);
    }

    public Map<String, Object> get(String id) {
        return plain(id);
    }

    /** Body ke fields; naya cover aaye to purana ImageKit se hatao. Django 202 deta tha. */
    public Map<String, Object> update(String id, Map<String, Object> data) {
        Map<String, Object> a = row(id);
        Map<String, Object> set = new LinkedHashMap<>();
        if (data.containsKey("name")) set.put("name", data.get("name"));
        if (data.containsKey("about")) set.put("about", data.get("about"));
        if (data.containsKey("dob")) set.put("dob", dob(data.get("dob")));
        String oldCover = (String) a.get("cover_image_key");
        String newCover = Body.str(data, "coverImageKey");
        if (data.containsKey("coverImageKey") && Body.truthy(newCover) && !newCover.equals(oldCover)) {
            set.put("cover_image_key", newCover);
            if (oldCover != null && !oldCover.isEmpty()) imageKit.delete(oldCover);
        }
        if (!set.isEmpty()) {
            List<String> parts = new ArrayList<>();
            set.keySet().forEach(k -> parts.add(k + " = :" + k));
            jdbc.sql("UPDATE artists SET " + String.join(", ", parts) + " WHERE id = :id").params(set).param("id", id).update();
        }
        if (data.containsKey("featured")) {
            Object f = data.get("featured");
            feature(id, f instanceof Boolean b ? b : "true".equalsIgnoreCase(String.valueOf(f)));
        }
        engines.artist(id);
        return plain(id);
    }

    /** Home hero ke liye artist chuno (true) ya hatao (false). Ek time pe ek hi featured: naya chuno to baaki hat jaate hain. */
    private void feature(String id, boolean on) {
        if (on) {
            jdbc.sql("UPDATE artists SET featured_at = NULL WHERE featured_at IS NOT NULL AND id <> :id").param("id", id).update();
            jdbc.sql("UPDATE artists SET featured_at = CURRENT_TIMESTAMP WHERE id = :id AND featured_at IS NULL").param("id", id).update();
        } else {
            jdbc.sql("UPDATE artists SET featured_at = NULL WHERE id = :id").param("id", id).update();
        }
    }

    /** Soft delete + delete chain. */
    public void delete(String id) {
        Map<String, Object> a = row(id);
        String status = (String) a.get("status");
        if ("DELETED".equals(status)) return;
        jdbc.sql("UPDATE artists SET status = 'DELETED' WHERE id = :id").param("id", id).update();
        counters.transition("ArtistsEntity", status, "DELETED");
        counters.transition("ArtistSongs_" + id, "ACTIVE", "DELETED");
        engines.evict("artists", id);
        engines.clear("artist_lists");
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("entityType", "ARTIST");
        entity.put("entityId", id);
        entity.put("entityTitle", a.get("name"));
        entity.put("coverImageKey", a.get("cover_image_key"));
        pipeline.startDelete(entity);
    }

    /** Artist ke naam wale ACTIVE songs. */
    public Map<String, Object> songs(String id, int page, int size, String searchRaw) {
        Map<String, Object> a = row(id);
        String name = (String) a.get("name");
        String search = searchRaw == null ? "" : searchRaw.trim();
        String w = " WHERE s.status = 'ACTIVE' AND (lower(s.artist_name) = lower(:name) OR s.artist_name ILIKE :nameLike)";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("name", name);
        params.put("nameLike", Body.like(name));
        if (!search.isEmpty()) {
            w += " AND (s.title ILIKE :q OR s.album ILIKE :q)";
            params.put("q", Body.like(search));
        }
        long total = jdbc.sql("SELECT count(*) FROM songs s" + w).params(params).query(Long.class).single();
        List<Map<String, Object>> rows = jdbc.sql("SELECT s.*, m.total_streams FROM songs s LEFT JOIN song_metadata m ON m.song_id = s.id"
                        + w + " ORDER BY s.created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();
        Map<String, Object> meta = counters.meta("ArtistSongs_" + id);
        return AdminJson.page(rows.stream().map(AdminJson::song).toList(), page, size,
                listMeta(meta == null ? "ArtistSongs_" + id : meta.get("id"), "ArtistSongs_" + id, total));
    }

    static Map<String, Object> listMeta(Object id, String entity, long total) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("entityName", entity);
        m.put("totalCount", total);
        m.put("activeCount", total);
        m.put("blockedCount", 0);
        m.put("deletedCount", 0);
        return m;
    }

    /** Detail / create / update: Django me annotation nahi hota, isliye followers / songs 0. */
    private Map<String, Object> plain(String id) {
        Map<String, Object> r = new LinkedHashMap<>(row(id));
        r.put("followers_total", 0);
        r.put("songs_total", 0);
        return json(r);
    }

    private Map<String, Object> row(String id) {
        return jdbc.sql("SELECT * FROM artists WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(AdminApiException::notFound);
    }

    static Map<String, Object> json(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id"));
        m.put("name", r.get("name"));
        m.put("about", r.get("about"));
        m.put("coverImageKey", r.get("cover_image_key"));
        m.put("dob", AdminJson.iso(r.get("dob")));
        m.put("status", r.get("status"));
        m.put("createdAt", AdminJson.seconds(r.get("created_at")));
        m.put("featured", r.get("featured_at") != null);
        m.put("followersCount", r.get("followers_total") == null ? 0 : ((Number) r.get("followers_total")).intValue());
        m.put("songCount", r.get("songs_total") == null ? 0 : ((Number) r.get("songs_total")).intValue());
        return m;
    }

    /** "2000-01-31", "2000-01-31T00:00:00" ya "...Z" -> LocalDateTime; khaali -> null. */
    static LocalDateTime dob(Object v) {
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        if (s.length() == 10) return LocalDate.parse(s).atStartOfDay();
        if (s.endsWith("Z") || s.matches(".*[+-]\\d\\d:\\d\\d$")) return OffsetDateTime.parse(s).toLocalDateTime();
        return LocalDateTime.parse(s);
    }
}
