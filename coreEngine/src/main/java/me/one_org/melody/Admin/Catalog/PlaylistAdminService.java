package me.one_org.melody.Admin.Catalog;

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

/** /admin/playlist/* - official playlists: list (streams ke saath), banana, badlana, soft delete, songs jodna / hatana. */
@Service
public class PlaylistAdminService {

    private final JdbcClient jdbc;
    private final Counters counters;
    private final EngineSync engines;
    private final ImageKit imageKit;
    private final Pipeline pipeline;

    public PlaylistAdminService(JdbcClient jdbc, Counters counters, EngineSync engines, ImageKit imageKit, Pipeline pipeline) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.engines = engines;
        this.imageKit = imageKit;
        this.pipeline = pipeline;
    }

    public Map<String, Object> list(int page, int size, String searchRaw, String statusRaw) {
        String search = searchRaw == null ? "" : searchRaw.trim();
        String status = statusRaw == null ? "" : statusRaw.trim();
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (!status.isEmpty() && !status.equalsIgnoreCase("ALL")) {
            where.add("p.status = :status");
            params.put("status", status.toUpperCase());
        } else if (status.isEmpty()) {
            where.add("p.status = 'ACTIVE'");
        }
        if (!search.isEmpty()) {
            where.add("(p.name ILIKE :q OR p.description ILIKE :q)");
            params.put("q", Body.like(search));
        }
        String w = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT p.*, coalesce((SELECT sum(m.total_streams) FROM playlist_songs ps
                                       JOIN song_metadata m ON m.song_id = ps.song_id WHERE ps.playlist_id = p.id), 0) AS streams_total
                  FROM playlists p""" + w + " ORDER BY p.created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();

        boolean hasFilters = !search.isEmpty() || (!status.isEmpty() && !status.equalsIgnoreCase("ACTIVE"));
        Map<String, Object> meta = counters.meta("PlaylistsEntity");
        long stored = meta == null ? 0 : ((Number) meta.get("totalCount")).longValue();
        long total = hasFilters || stored <= 0
                ? jdbc.sql("SELECT count(*) FROM playlists p" + w).params(params).query(Long.class).single() : stored;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", meta == null ? "PlaylistsEntity" : meta.get("id"));
        m.put("entityName", "PlaylistsEntity");
        m.put("totalCount", total);
        m.put("activeCount", meta == null ? total : meta.get("activeCount"));
        m.put("blockedCount", 0);
        m.put("deletedCount", meta == null ? 0 : meta.get("deletedCount"));
        return AdminJson.page(rows.stream().map(PlaylistAdminService::json).toList(), page, size, m);
    }

    public Map<String, Object> create(Map<String, Object> data) {
        String name = Body.trimmed(data, "name");
        if (name.isEmpty()) throw AdminApiException.badRequest("Playlist name is required");
        String id = UUID.randomUUID().toString();
        String cover = Body.str(data, "coverImageKey");
        jdbc.sql("""
                INSERT INTO playlists (id, name, description, cover_image_key, video_key, total_songs, status, created_at, updated_at)
                VALUES (:id, :name, :desc, :cover, :video, 0, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """).param("id", id).param("name", name).param("desc", Body.str(data, "description"))
                .param("cover", cover == null ? "" : cover).param("video", Body.str(data, "videoKey")).update();
        counters.increment("PlaylistsEntity", "ACTIVE");
        counters.set("PlaylistSongs_" + id, 0, 0, 0, 0);
        engines.playlist(id);
        return json(row(id));
    }

    public Map<String, Object> get(String id) {
        return json(row(id));
    }

    /** Cover badle to purana hatao; videoKey khaali / "null" = video hatao, naya = purana hata ke naya. */
    public Map<String, Object> update(String id, Map<String, Object> data) {
        Map<String, Object> p = row(id);
        Map<String, Object> set = new LinkedHashMap<>();
        if (data.containsKey("name")) set.put("name", data.get("name"));
        if (data.containsKey("description")) set.put("description", data.get("description"));
        String oldCover = (String) p.get("cover_image_key");
        String newCover = Body.str(data, "coverImageKey");
        if (data.containsKey("coverImageKey") && Body.truthy(newCover) && !newCover.equals(oldCover)) {
            set.put("cover_image_key", newCover);
            if (oldCover != null && !oldCover.isEmpty()) imageKit.delete(oldCover);
        }
        if (data.containsKey("videoKey")) {
            String oldVideo = (String) p.get("video_key");
            String v = Body.trimmed(data, "videoKey");
            if (v.isEmpty() || v.equalsIgnoreCase("null")) {
                if (oldVideo != null && !oldVideo.isEmpty()) imageKit.delete(oldVideo);
                set.put("video_key", null);
            } else if (!v.equals(oldVideo)) {
                if (oldVideo != null && !oldVideo.isEmpty()) imageKit.delete(oldVideo);
                set.put("video_key", v);
            }
        }
        List<String> parts = new ArrayList<>();
        set.keySet().forEach(k -> parts.add(k + " = :" + k));
        parts.add("updated_at = CURRENT_TIMESTAMP");
        jdbc.sql("UPDATE playlists SET " + String.join(", ", parts) + " WHERE id = :id").params(set).param("id", id).update();
        engines.playlist(id);
        return json(row(id));
    }

    public void delete(String id) {
        Map<String, Object> p = row(id);
        String status = (String) p.get("status");
        if ("DELETED".equals(status)) return;
        jdbc.sql("UPDATE playlists SET status = 'DELETED', updated_at = CURRENT_TIMESTAMP WHERE id = :id").param("id", id).update();
        counters.transition("PlaylistsEntity", status, "DELETED");
        counters.transition("PlaylistSongs_" + id, "ACTIVE", "DELETED");
        engines.evict("playlists", id);
        engines.clear("playlist_lists");
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("entityType", "PLAYLIST");
        entity.put("entityId", id);
        entity.put("entityTitle", p.get("name"));
        entity.put("coverImageKey", p.get("cover_image_key"));
        entity.put("videoKey", p.get("video_key"));
        pipeline.startDelete(entity);
    }

    /** Playlist ke ACTIVE songs (featured, search). */
    public Map<String, Object> songs(String id, int page, int size, String searchRaw, String featured) {
        row(id);
        String search = searchRaw == null ? "" : searchRaw.trim();
        String w = " WHERE s.status = 'ACTIVE' AND s.id IN (SELECT song_id FROM playlist_songs WHERE playlist_id = :pid)";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("pid", id);
        if (featured != null && !featured.isBlank()) {
            w += " AND s.is_featured = :f";
            params.put("f", Body.isTrue(featured.trim()));
        }
        if (!search.isEmpty()) {
            w += " AND (s.title ILIKE :q OR s.artist_name ILIKE :q OR s.album ILIKE :q)";
            params.put("q", Body.like(search));
        }
        long total = jdbc.sql("SELECT count(*) FROM songs s" + w).params(params).query(Long.class).single();
        List<Map<String, Object>> rows = jdbc.sql("SELECT s.*, m.total_streams FROM songs s LEFT JOIN song_metadata m ON m.song_id = s.id"
                        + w + " ORDER BY s.created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();
        Map<String, Object> meta = counters.meta("PlaylistSongs_" + id);
        return AdminJson.page(rows.stream().map(AdminJson::song).toList(), page, size,
                ArtistAdminService.listMeta(meta == null ? "PlaylistSongs_" + id : meta.get("id"), "PlaylistSongs_" + id, total));
    }

    /** Song jodo (pehle se ho to kuch nahi); naya juda to total_songs +1 DB me hi. */
    public Map<String, Object> addSong(String id, Map<String, Object> data) {
        row(id);
        String songId = Body.str(data, "songId");
        if (!Body.truthy(songId)) throw AdminApiException.badRequest("songId is required");
        if (jdbc.sql("SELECT count(*) FROM songs WHERE id = :id").param("id", songId).query(Long.class).single() == 0) {
            throw AdminApiException.notFound();
        }
        int added = jdbc.sql("""
                INSERT INTO playlist_songs (playlist_id, song_id) VALUES (:p, :s) ON CONFLICT DO NOTHING
                """).param("p", id).param("s", songId).update();
        if (added > 0) {
            jdbc.sql("UPDATE playlists SET total_songs = coalesce(total_songs, 0) + 1 WHERE id = :id").param("id", id).update();
            counters.increment("PlaylistSongs_" + id, "ACTIVE");
            engines.evict("playlists", id);
        }
        return json(row(id));
    }

    public Map<String, Object> removeSong(String id, String songId) {
        row(id);
        int removed = jdbc.sql("DELETE FROM playlist_songs WHERE playlist_id = :p AND song_id = :s")
                .param("p", id).param("s", songId).update();
        if (removed > 0) {
            jdbc.sql("UPDATE playlists SET total_songs = greatest(0, coalesce(total_songs, 0) - :n) WHERE id = :id")
                    .param("n", removed).param("id", id).update();
            counters.decrement("PlaylistSongs_" + id, "ACTIVE");
            engines.evict("playlists", id);
        }
        return json(row(id));
    }

    private Map<String, Object> row(String id) {
        return jdbc.sql("SELECT * FROM playlists WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(AdminApiException::notFound);
    }

    static Map<String, Object> json(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id"));
        m.put("name", r.get("name"));
        m.put("description", r.get("description"));
        m.put("coverImageKey", r.get("cover_image_key"));
        m.put("videoKey", r.get("video_key"));
        m.put("totalSongs", r.get("total_songs"));
        m.put("status", r.get("status"));
        m.put("createdAt", AdminJson.seconds(r.get("created_at")));
        m.put("updatedAt", AdminJson.seconds(r.get("updated_at")));
        m.put("streams", r.get("streams_total") == null ? 0 : ((Number) r.get("streams_total")).longValue());
        return m;
    }
}
