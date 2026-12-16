package me.one_org.melody.Admin.Songs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.UploadJobs;

/** Admin songs: list (filters), genre chips, detail, edit, featured, soft delete, upload / reprocess jobs (Django catalog/views.py). */
@Service
@Slf4j
public class SongAdminService {

    private static final String SELECT = "SELECT s.*, m.total_streams FROM songs s LEFT JOIN song_metadata m ON m.song_id = s.id";

    private final JdbcClient jdbc;
    private final Counters counters;
    private final EngineSync engines;
    private final ImageKit imageKit;
    private final Pipeline pipeline;
    private final UploadJobs uploads;

    public SongAdminService(JdbcClient jdbc, Counters counters, EngineSync engines, ImageKit imageKit,
                            Pipeline pipeline, UploadJobs uploads) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.engines = engines;
        this.imageKit = imageKit;
        this.pipeline = pipeline;
        this.uploads = uploads;
    }

    /** List ke filters (query params jaise aate hain). */
    public record Filters(String search, String status, String genre, String language, String country, String featured,
                          String hasVideo, String hasFullVideo, String hasLyrics, String sort, String genreExact) {}

    public Map<String, Object> list(int page, int size, Filters f) {
        String search = trim(f.search());
        String status = trim(f.status());
        String genre = trim(f.genre());
        String lang = trim(f.language());
        String country = trim(f.country());
        String featured = f.featured();

        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (!status.isEmpty() && !status.equalsIgnoreCase("ALL")) {
            where.add("s.status = :status");
            params.put("status", status.toUpperCase());
        } else if (status.isEmpty()) {
            where.add("s.status = 'ACTIVE'");
        }
        if (!genre.isEmpty() && !genre.equalsIgnoreCase("ALL")) {
            // genreExact: chip ka exact match; warna naam ke andar kahin bhi
            if (Body.isTrue(f.genreExact())) {
                where.add("lower(s.genre) = lower(:genre)");
                params.put("genre", genre);
            } else {
                where.add("s.genre ILIKE :genre");
                params.put("genre", Body.like(genre));
            }
        }
        if (!lang.isEmpty() && !lang.equalsIgnoreCase("ALL")) {
            where.add("lower(s.language) = lower(:lang)");
            params.put("lang", lang);
        }
        if (!country.isEmpty() && !country.equalsIgnoreCase("ALL")) {
            where.add("lower(s.country) = lower(:country)");
            params.put("country", country);
        }
        boolean featuredSet = featured != null && !featured.isBlank();
        if (featuredSet) {
            where.add("s.is_featured = :featured");
            params.put("featured", Body.isTrue(featured.trim()));
        }
        if (Body.isTrue(f.hasVideo())) where.add("coalesce(s.video_key, '') <> ''");
        if (Body.isTrue(f.hasFullVideo())) where.add("coalesce(s.full_video_key, '') <> ''");
        if (Body.isTrue(f.hasLyrics())) where.add("s.lrclib_id IS NOT NULL AND s.lrclib_id NOT IN ('', '0')");
        if (!search.isEmpty()) {
            where.add("(s.title ILIKE :q OR s.artist_name ILIKE :q OR s.album ILIKE :q OR s.genre ILIKE :q"
                    + " OR s.country ILIKE :q OR s.language ILIKE :q)");
            params.put("q", Body.like(search));
        }
        String whereSql = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        String order = "streams".equalsIgnoreCase(trim(f.sort()))
                ? " ORDER BY m.total_streams DESC NULLS LAST, s.created_at DESC"
                : " ORDER BY s.created_at DESC";

        List<Map<String, Object>> rows = jdbc.sql(SELECT + whereSql + order + " LIMIT :limit OFFSET :offset")
                .params(params).param("limit", size).param("offset", page * size)
                .query().listOfRows();

        boolean hasFilters = !search.isEmpty()
                || (!genre.isEmpty() && !genre.equalsIgnoreCase("ALL"))
                || (!lang.isEmpty() && !lang.equalsIgnoreCase("ALL"))
                || (!country.isEmpty() && !country.equalsIgnoreCase("ALL"))
                || featuredSet
                || Body.isTrue(f.hasVideo()) || Body.isTrue(f.hasFullVideo()) || Body.isTrue(f.hasLyrics())
                || (!status.isEmpty() && !status.equalsIgnoreCase("ACTIVE"));

        Map<String, Object> meta = counters.meta("SongsEntity");
        long stored = meta == null ? 0 : ((Number) meta.get("totalCount")).longValue();
        long total = (hasFilters || stored <= 0)
                ? jdbc.sql("SELECT count(*) FROM songs s" + whereSql).params(params).query(Long.class).single()
                : stored;

        Map<String, Object> metaDict = new LinkedHashMap<>();
        metaDict.put("id", meta == null ? "SongsEntity" : meta.get("id"));
        metaDict.put("entityName", "SongsEntity");
        metaDict.put("totalCount", total);
        metaDict.put("activeCount", meta == null ? total : meta.get("activeCount"));
        metaDict.put("blockedCount", meta == null ? 0 : meta.get("blockedCount"));
        metaDict.put("deletedCount", meta == null ? 0 : meta.get("deletedCount"));
        return AdminJson.page(rows.stream().map(AdminJson::song).toList(), page, size, metaDict);
    }

    /** Active songs ke genre + ginti (Songs page ke chips). */
    public List<Map<String, Object>> genres(int limit) {
        return jdbc.sql("""
                SELECT genre, count(*) AS c FROM songs
                 WHERE status = 'ACTIVE' AND genre IS NOT NULL AND genre <> ''
                 GROUP BY genre ORDER BY c DESC, genre LIMIT :limit
                """).param("limit", Math.min(limit, 50)).query().listOfRows().stream()
                .map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("genre", r.get("genre"));
                    m.put("count", ((Number) r.get("c")).longValue());
                    return m;
                }).toList();
    }

    public Map<String, Object> get(String id) {
        return AdminJson.song(row(id));
    }

    /** Naya song upload: job banao (song finalize webhook banayega). 201 {jobId, status}. */
    public Map<String, Object> create(Map<String, Object> data) {
        String tempSong = Body.trimmed(data, "tempSongKey");
        String tempVideo = Body.trimmed(data, "tempVideoKey");
        if (tempSong.isEmpty() && tempVideo.isEmpty()) {
            throw AdminApiException.badRequest(
                    "Either audio file (tempSongKey) or full video file (tempVideoKey) must be provided");
        }
        Integer previewStart = data.get("previewStartTime") != null
                ? Body.intOrNull(data.get("previewStartTime")) : Body.minSec(data, "previewStart");
        if (previewStart != null && previewStart < 0) previewStart = null;
        Integer previewEnd = data.get("previewEndTime") != null
                ? Body.intOrNull(data.get("previewEndTime")) : Body.minSec(data, "previewEnd");
        if (previewEnd != null && previewEnd < 0) previewEnd = null;

        String country = Body.str(data, "country");
        String jobId = uploads.create(new UploadJobs.Spec(
                orDefault(Body.str(data, "title"), ""), orDefault(Body.str(data, "artistName"), ""),
                tempSong.isEmpty() ? null : tempSong, tempVideo.isEmpty() ? null : tempVideo,
                Body.minSec(data, "clipStart"), Body.minSec(data, "clipEnd"), previewStart, previewEnd,
                orDefault(Body.str(data, "imageKey"), ""), Body.str(data, "videoKey"),
                orDefault(Body.str(data, "language"), "English"), orDefault(Body.str(data, "lrclibId"), "0"),
                Body.str(data, "genre"), Body.str(data, "album"),
                country == null || country.isEmpty() ? "India" : country,
                UUID.randomUUID().toString(), false, false));
        return Map.of("jobId", jobId, "status", "PENDING");
    }

    /** Body me aaye fields badlo; artist / status badle to counters shift; nayi image / video pe purani ImageKit se hatao. */
    public Map<String, Object> update(String id, Map<String, Object> data) {
        Map<String, Object> song = row(id);
        Map<String, Object> set = new LinkedHashMap<>();
        String status = (String) song.get("status");
        String artist = (String) song.get("artist_name");

        String title = Body.trimmed(data, "title");
        if (data.containsKey("title") && !title.isEmpty()) set.put("title", title);

        String newArtist = Body.trimmed(data, "artistName");
        if (data.containsKey("artistName") && !newArtist.isEmpty() && !newArtist.equals(artist)) {
            set.put("artist_name", newArtist);
            if (artist != null && !artist.isBlank()) {
                String old = artistId(artist);
                if (old != null) counters.decrement("ArtistSongs_" + old, status);
            }
            String now = artistId(newArtist);
            if (now != null) counters.increment("ArtistSongs_" + now, status);
            artist = newArtist;
        }

        String newStatus = Body.trimmed(data, "status").toUpperCase();
        if (data.containsKey("status") && !newStatus.isEmpty() && !newStatus.equals(status)) {
            set.put("status", newStatus);
            moveStatus(id, artist, status, newStatus);
        }

        String lang = Body.trimmed(data, "language");
        if (data.containsKey("language") && !lang.isEmpty()) set.put("language", lang);
        if (data.containsKey("genre")) set.put("genre", Body.truthy(data.get("genre")) ? Body.trimmed(data, "genre") : null);
        if (data.containsKey("album")) set.put("album", Body.truthy(data.get("album")) ? Body.trimmed(data, "album") : null);
        if (data.containsKey("country")) set.put("country", Body.truthy(data.get("country")) ? Body.trimmed(data, "country") : "India");
        if (data.containsKey("lrclibId") && Body.truthy(data.get("lrclibId"))) set.put("lrclib_id", Body.str(data, "lrclibId"));
        if (data.containsKey("isFeatured")) set.put("is_featured", Body.truthy(data.get("isFeatured")));
        if (data.containsKey("previewStartTime")) set.put("preview_start_time", nonNegative(data.get("previewStartTime")));
        if (data.containsKey("previewEndTime")) set.put("preview_end_time", nonNegative(data.get("previewEndTime")));

        String oldImage = null;
        String image = Body.str(data, "imageKey");
        if (Body.truthy(image) && !image.equals(song.get("image_key"))) {
            oldImage = (String) song.get("image_key");
            set.put("image_key", image);
        }

        String oldVideo = null;
        if (data.containsKey("videoKey")) {
            String v = Body.trimmed(data, "videoKey");
            String current = (String) song.get("video_key");
            if (v.isEmpty() || v.equalsIgnoreCase("null")) {
                if (current != null && !current.isEmpty()) {
                    oldVideo = current;
                    set.put("video_key", null);
                }
            } else if (!v.equals(current)) {
                oldVideo = current;
                set.put("video_key", v);
            }
        }
        if (data.containsKey("fullVideoKey")) {
            String fv = Body.trimmed(data, "fullVideoKey");
            set.put("full_video_key", fv.isEmpty() || fv.equalsIgnoreCase("null") ? null : fv);
        }

        if (!set.isEmpty()) {
            List<String> parts = new ArrayList<>();
            Map<String, Object> params = new LinkedHashMap<>();
            int i = 0;
            for (Map.Entry<String, Object> e : set.entrySet()) {
                parts.add(e.getKey() + " = :v" + i);
                params.put("v" + i, e.getValue());
                i++;
            }
            jdbc.sql("UPDATE songs SET " + String.join(", ", parts) + " WHERE id = :id").params(params).param("id", id).update();
        }

        if (oldImage != null && !oldImage.isEmpty()) imageKit.delete(oldImage);
        if (oldVideo != null && !oldVideo.isEmpty()) imageKit.delete(oldVideo);
        engines.song(id);
        return get(id);
    }

    /** Soft delete: status DELETED, counters, phir delete chain (Algolia, Recombee, ImageKit, S3, hard delete). */
    public void delete(String id) {
        Map<String, Object> song = row(id);
        String status = (String) song.get("status");
        if ("DELETED".equals(status)) return;
        jdbc.sql("UPDATE songs SET status = 'DELETED' WHERE id = :id").param("id", id).update();
        moveStatus(id, (String) song.get("artist_name"), status, "DELETED");
        engines.evict("songs", id);
        engines.clear("featured_songs");
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("entityType", "SONG");
        entity.put("entityId", id);
        entity.put("entityTitle", song.get("title"));
        entity.put("songKey", song.get("song_key"));
        entity.put("imageKey", song.get("image_key"));
        entity.put("videoKey", song.get("video_key"));
        entity.put("fullVideoKey", song.get("full_video_key"));
        pipeline.startDelete(entity);
    }

    /** featured diya to wahi, warna ulta (toggle). */
    public Map<String, Object> featured(String id, Map<String, Object> data) {
        Map<String, Object> song = row(id);
        boolean now = data != null && data.containsKey("featured")
                ? Body.truthy(data.get("featured"))
                : !Boolean.TRUE.equals(song.get("is_featured"));
        jdbc.sql("UPDATE songs SET is_featured = :f WHERE id = :id").param("f", now).param("id", id).update();
        engines.song(id);
        return get(id);
    }

    /** Audio nayi file se (tempSongKey zaroori). 202 {jobId, status}. */
    public Map<String, Object> reprocessAudio(String id, Map<String, Object> data) {
        Map<String, Object> song = row(id);
        String tempSong = Body.trimmed(data, "tempSongKey");
        if (tempSong.isEmpty()) throw AdminApiException.badRequest("tempSongKey is required for audio reprocessing");
        String jobId = uploads.create(UploadJobs.fromSong(song, tempSong, Body.trimmedOrNull(data, "tempVideoKey"),
                null, null, true, false));
        return Map.of("jobId", jobId, "status", "PENDING");
    }

    /** Video nayi file se (tempVideoKey zaroori). 202 {jobId, status}. */
    public Map<String, Object> reprocessVideo(String id, Map<String, Object> data) {
        Map<String, Object> song = row(id);
        String tempVideo = Body.trimmed(data, "tempVideoKey");
        if (tempVideo.isEmpty()) throw AdminApiException.badRequest("tempVideoKey is required for video reprocessing");
        String jobId = uploads.create(UploadJobs.fromSong(song, null, tempVideo,
                Body.minSec(data, "clipStart"), Body.minSec(data, "clipEnd"), false, true));
        return Map.of("jobId", jobId, "status", "PENDING");
    }

    /** Kho gayi audio aur / ya video dobara (dono me se ek zaroori). 202 {jobId, status}. */
    public Map<String, Object> recoverMedia(String id, Map<String, Object> data) {
        Map<String, Object> song = row(id);
        String tempSong = Body.trimmedOrNull(data, "tempSongKey");
        String tempVideo = Body.trimmedOrNull(data, "tempVideoKey");
        if (tempSong == null && tempVideo == null) {
            throw AdminApiException.badRequest(
                    "Either replacement audio (tempSongKey) or video (tempVideoKey) must be provided");
        }
        String jobId = uploads.create(UploadJobs.fromSong(song, tempSong, tempVideo,
                Body.minSec(data, "clipStart"), Body.minSec(data, "clipEnd"), tempSong != null, tempVideo != null));
        return Map.of("jobId", jobId, "status", "PENDING");
    }

    /** Status badla: songs, artist ke songs aur jin playlists me song hai unke counters. */
    private void moveStatus(String songId, String artist, String from, String to) {
        counters.transition("SongsEntity", from, to);
        if (artist != null && !artist.isBlank()) {
            String a = artistId(artist);
            if (a != null) counters.transition("ArtistSongs_" + a, from, to);
        }
        for (String pl : jdbc.sql("SELECT playlist_id FROM playlist_songs WHERE song_id = :id").param("id", songId)
                .query(String.class).list()) {
            counters.transition("PlaylistSongs_" + pl, from, to);
        }
    }

    private String artistId(String name) {
        return jdbc.sql("SELECT id FROM artists WHERE lower(name) = lower(:n) LIMIT 1").param("n", name.trim())
                .query(String.class).optional().orElse(null);
    }

    private Map<String, Object> row(String id) {
        return jdbc.sql(SELECT + " WHERE s.id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(AdminApiException::notFound);
    }


    private static Integer nonNegative(Object v) {
        Integer i = Body.intOrNull(v);
        return i == null || i < 0 ? null : i;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String orDefault(String s, String def) {
        return s == null ? def : s;
    }
}
