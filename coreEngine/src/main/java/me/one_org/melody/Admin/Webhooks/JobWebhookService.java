package me.one_org.melody.Admin.Webhooks;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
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
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.S3Files;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Enums.StatusEnum;
import tools.jackson.databind.json.JsonMapper;

/**
 * audioProcessing ke upload callbacks (/webhook/job/*), Django
 * webhooks/views.py jaisa:
 * transcoding-started -> transcoded -> save-recommendation -> save-search ->
 * finalize (ya failed).
 * Timestamps naive UTC me (DB TIMESTAMP columns).
 */
@Service
@Slf4j
public class JobWebhookService {

    /** Pipeline jo audio features bhejti hai, is order me jobs table me. */
    static final List<String> FEATURES = List.of("tempo", "danceability", "energy", "valence", "acousticness",
            "instrumentalness", "liveness", "speechiness", "loudness", "key", "mode");
    /** Jin features pe app ranking karta hai (V15 + V31: all 11) - job se song pe copy hote hain. */
    static final List<String> SONG_FEATURES = FEATURES;
    private static final List<String> INT_FEATURES = List.of("key", "mode");

    private final JdbcClient jdbc;
    private final Counters counters;
    private final EngineSync engines;
    private final S3Files s3;
    private final ImageKit imageKit;
    private final NewReleaseMail releaseMail;
    private final JsonMapper json = JsonMapper.builder().build();

    public JobWebhookService(JdbcClient jdbc, Counters counters, EngineSync engines, S3Files s3, ImageKit imageKit,
            NewReleaseMail releaseMail) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.engines = engines;
        this.s3 = s3;
        this.imageKit = imageKit;
        this.releaseMail = releaseMail;
    }

    /** GET /webhook/job/{id}: pipeline ko job ki poori detail. */
    public Map<String, Object> detail(String id) {
        Map<String, Object> j = job(id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", j.get("id"));
        m.put("title", j.get("title"));
        m.put("artistName", j.get("artist_name"));
        m.put("duration", j.get("duration"));
        m.put("tempSongKey", j.get("temp_song_key"));
        m.put("tempVideoKey", j.get("temp_video_key"));
        m.put("songKey", j.get("song_key"));
        m.put("fullVideoKey", j.get("full_video_key"));
        m.put("imageKey", j.get("image_key"));
        m.put("videoKey", j.get("video_key"));
        m.put("clipStartSec", j.get("clip_start_sec"));
        m.put("clipEndSec", j.get("clip_end_sec"));
        m.put("previewStartTime", j.get("preview_start_time"));
        m.put("previewEndTime", j.get("preview_end_time"));
        m.put("language", j.get("language"));
        m.put("genre", j.get("genre"));
        m.put("lrclibId", j.get("lrclib_id"));
        m.put("songId", j.get("song_id"));
        m.put("transcodingId", j.get("transcoding_id"));
        m.put("transcodingAttempt", j.get("transcoding_attempt"));
        m.put("transcoded", j.get("transcoded"));
        m.put("savedInSearch", j.get("saved_in_search"));
        m.put("savedInRecommendation", j.get("saved_in_recommendation"));
        m.put("isVideoReprocess", Boolean.TRUE.equals(j.get("is_video_reprocess")));
        m.put("isAudioReprocess", Boolean.TRUE.equals(j.get("is_audio_reprocess")));
        m.put("status", j.get("status"));
        m.put("currentStage", j.get("current_stage"));
        for (String f : FEATURES)
            m.put(f, j.get(f));
        m.put("audioFeatures", AdminJson.jsonb(j.get("audio_features")));
        m.put("createdAt", AdminJson.iso(j.get("created_at")));
        return m;
    }

    public void transcodingStarted(String id, Map<String, Object> body) {
        Map<String, Object> j = job(id);
        Object processingId = body == null ? null : body.get("processingId");
        jdbc.sql("""
                UPDATE jobs SET transcoding_id = coalesce(:pid, transcoding_id),
                       transcoding_attempt = coalesce(transcoding_attempt, 0) + 1,
                       transcoding_started_at = :now, status = 'PROCESSING', current_stage = 'TRANSCODING'
                 WHERE id = :id
                """)
                .param("pid",
                        processingId == null || String.valueOf(processingId).isEmpty() ? null
                                : String.valueOf(processingId))
                .param("now", now()).param("id", id).update();
    }

    /** HLS ban gaya: keys, duration, features save; agla stage. */
    public void transcoded(String id, Map<String, Object> data) {
        Map<String, Object> j = job(id);
        if (data == null || data.isEmpty())
            throw AdminApiException.badRequest("Body required");
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        if (data.containsKey("songKey"))
            set.put("song_key", data.get("songKey"));
        if (data.containsKey("duration"))
            set.put("duration", toInt(data.get("duration")));
        if (data.containsKey("fullVideoKey"))
            set.put("full_video_key", data.get("fullVideoKey"));
        if (data.containsKey("videoKey"))
            set.put("video_key", data.get("videoKey"));

        Object features = data.get("audioFeatures");
        if (features instanceof Map<?, ?> f && !f.isEmpty()) {
            putFeatures(set, cast(f));
            set.put("audio_features", f);
        } else if (data.containsKey("tempo")) {
            putFeatures(set, data);
            Map<String, Object> all = new LinkedHashMap<>();
            for (String name : FEATURES)
                all.put(name, data.containsKey(name) ? data.get(name) : j.get(name));
            set.put("audio_features", all);
        }
        set.put("transcoded", true);
        set.put("transcoded_at", now);
        LocalDateTime started = AdminJson.local(j.get("transcoding_started_at"));
        if (started != null)
            set.put("transcoding_duration_ms", ms(now, started));
        if (!"COMPLETED".equals(j.get("status"))) {
            boolean reprocess = Boolean.TRUE.equals(j.get("is_video_reprocess"))
                    || Boolean.TRUE.equals(j.get("is_audio_reprocess"));
            set.put("current_stage", reprocess ? "FINALIZING" : "RECOMMENDATION_INDEXING");
        }
        update(id, set);
    }

    /** Features baad me aaye; job COMPLETED ho to song pe bhi. */
    public Map<String, Object> audioFeatures(String id, Map<String, Object> data) {
        Map<String, Object> j = job(id);
        Object raw = data == null ? null : (data.containsKey("audioFeatures") ? data.get("audioFeatures") : data);
        if (raw instanceof Map<?, ?> f && !f.isEmpty()) {
            Map<String, Object> set = new LinkedHashMap<>();
            putFeatures(set, cast(f));
            set.put("audio_features", f);
            update(id, set);
            if ("COMPLETED".equals(j.get("status"))) {
                try {
                    copyFeaturesToSong(job(id), (String) j.get("song_id"));
                } catch (RuntimeException e) {
                    log.warn("Could not copy late audio features onto song {}: {}", j.get("song_id"), e.getMessage());
                }
            }
        }
        return Map.of("status", "saved", "jobId", id);
    }

    public void saveRecommendation(String id) {
        Map<String, Object> j = job(id);
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("saved_in_recommendation", true);
        set.put("recommendation_saved_at", now);
        LocalDateTime prev = first(AdminJson.local(j.get("transcoded_at")), AdminJson.local(j.get("created_at")));
        if (prev != null)
            set.put("recommendation_duration_ms", ms(now, prev));
        if (!"COMPLETED".equals(j.get("status")))
            set.put("current_stage", "SEARCH_INDEXING");
        update(id, set);
        engines.pushRecommendation(songFromJob(job(id)));
    }

    public Map<String, Object> saveSearch(String id) {
        Map<String, Object> j = job(id);
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("saved_in_search", true);
        set.put("search_saved_at", now);
        LocalDateTime prev = first(AdminJson.local(j.get("recommendation_saved_at")),
                AdminJson.local(j.get("transcoded_at")),
                AdminJson.local(j.get("created_at")));
        if (prev != null)
            set.put("search_duration_ms", ms(now, prev));
        if (!"COMPLETED".equals(j.get("status")))
            set.put("current_stage", "FINALIZING");
        update(id, set);
        engines.pushSearch(songFromJob(job(id)));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "indexed");
        out.put("songId", j.get("song_id"));
        return out;
    }

    /**
     * Aakhri step: song banao / badlo, job COMPLETED. Idempotent. null = normal 200
     * (khaali body).
     */
    public Map<String, Object> finalizeJob(String id) {
        Map<String, Object> j = job(id);
        if ("COMPLETED".equals(j.get("status"))) {
            if (!"COMPLETED".equals(j.get("current_stage"))) {
                jdbc.sql("UPDATE jobs SET current_stage = 'COMPLETED' WHERE id = :id").param("id", id).update();
            }
            return Map.of("status", "already_completed", "jobId", id);
        }
        String oldStatus = (String) j.get("status");
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("completed_at", now);
        LocalDateTime prev = first(AdminJson.local(j.get("search_saved_at")), AdminJson.local(j.get("transcoded_at")),
                AdminJson.local(j.get("created_at")));
        if (prev != null)
            set.put("finalize_duration_ms", ms(now, prev));
        LocalDateTime created = AdminJson.local(j.get("created_at"));
        if (created != null)
            set.put("total_duration_ms", ms(now, created));

        s3.deleteObject((String) j.get("temp_song_key"), s3.tempBucket());
        s3.deleteObject((String) j.get("temp_video_key"), s3.tempBucket());

        String songId = (String) j.get("song_id");
        boolean audio = Boolean.TRUE.equals(j.get("is_audio_reprocess"));
        boolean video = Boolean.TRUE.equals(j.get("is_video_reprocess"));
        boolean created_ = false;

        if (audio || video) {
            Map<String, Object> song = songRow(songId);
            if (song != null) {
                Map<String, Object> s = new LinkedHashMap<>();
                if (audio) {
                    String old = (String) song.get("song_key");
                    if (old != null && !old.isEmpty() && !old.equals(j.get("song_key")))
                        s3.deletePrefix(old, s3.productionBucket());
                    s.put("song_key", j.get("song_key"));
                    s.put("duration", truthyInt(j.get("duration")) ? j.get("duration") : song.get("duration"));
                }
                if (video) {
                    String oldVid = (String) song.get("video_key");
                    if (oldVid != null && !oldVid.isEmpty() && !oldVid.equals(j.get("video_key")))
                        imageKit.delete(oldVid);
                    String oldFull = (String) song.get("full_video_key");
                    if (oldFull != null && !oldFull.isEmpty() && !oldFull.equals(j.get("full_video_key"))) {
                        s3.deletePrefix(oldFull, s3.productionBucket());
                    }
                    s.put("video_key", j.get("video_key"));
                    s.put("full_video_key", j.get("full_video_key"));
                }
                songFeatures(s, j);
                updateSong(songId, s);
                engines.song(songId);
            }
        } else {
            Map<String, Object> song = songRow(songId);
            if (song == null) {
                jdbc.sql(
                        """
                                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, video_key, full_video_key,
                                                   preview_start_time, preview_end_time, language, lrclib_id, genre, album, country,
                                                   job_id, status, is_featured, tempo, energy, valence, danceability,
                                                   acousticness, instrumentalness, liveness, speechiness, loudness, "key", mode, created_at)
                                VALUES (:id, :title, :artist, :duration, :songKey, :image, :video, :full, :pStart, :pEnd, :lang, :lrc,
                                        :genre, :album, :country, :jobId, 'ACTIVE', false, :tempo, :energy, :valence, :dance,
                                        :acousticness, :instrumentalness, :liveness, :speechiness, :loudness, :key, :mode, :now)
                                """)
                        .param("id", songId).param("title", j.get("title")).param("artist", j.get("artist_name"))
                        .param("duration", truthyInt(j.get("duration")) ? j.get("duration") : 0)
                        .param("songKey", orEmpty(j.get("song_key"))).param("image", orEmpty(j.get("image_key")))
                        .param("video", j.get("video_key")).param("full", j.get("full_video_key"))
                        .param("pStart", j.get("preview_start_time")).param("pEnd", j.get("preview_end_time"))
                        .param("lang", blank(j.get("language")) ? "unknown" : j.get("language"))
                        .param("lrc", j.get("lrclib_id")).param("genre", j.get("genre")).param("album", j.get("album"))
                        .param("country", blank(j.get("country")) ? "India" : j.get("country"))
                        .param("jobId", id).param("tempo", j.get("tempo")).param("energy", j.get("energy"))
                        .param("valence", j.get("valence")).param("dance", j.get("danceability"))
                        .param("acousticness", j.get("acousticness"))
                        .param("instrumentalness", j.get("instrumentalness"))
                        .param("liveness", j.get("liveness"))
                        .param("speechiness", j.get("speechiness"))
                        .param("loudness", j.get("loudness"))
                        .param("key", j.get("key"))
                        .param("mode", j.get("mode"))
                        .param("now", now)
                        .update();
                created_ = true;
            } else {
                // Pehle se hai (retry): job ki values jo khaali nahi hain wo lagao, status
                // ACTIVE
                Map<String, Object> s = new LinkedHashMap<>();
                for (String[] f : new String[][] { { "title", "title" }, { "artist_name", "artist_name" },
                        { "song_key", "song_key" },
                        { "image_key", "image_key" }, { "video_key", "video_key" },
                        { "full_video_key", "full_video_key" },
                        { "genre", "genre" }, { "album", "album" }, { "country", "country" },
                        { "language", "language" },
                        { "lrclib_id", "lrclib_id" } }) {
                    if (!blank(j.get(f[0])))
                        s.put(f[1], j.get(f[0]));
                }
                for (String f : List.of("duration", "preview_start_time", "preview_end_time")) {
                    if (truthyInt(j.get(f)))
                        s.put(f, j.get(f));
                }
                s.put("status", "ACTIVE");
                songFeatures(s, j);
                updateSong(songId, s);
            }
            jdbc.sql("""
                    INSERT INTO song_metadata (id, song_id, total_streams)
                    SELECT :mid, :sid, 0 WHERE NOT EXISTS (SELECT 1 FROM song_metadata WHERE song_id = :sid)
                    """).param("mid", UUID.randomUUID().toString()).param("sid", songId).update();
            engines.song(songId);
            if (created_) {
                counters.increment("SongsEntity", "ACTIVE");
                String artist = (String) j.get("artist_name");
                if (artist != null && !artist.isBlank()) {
                    jdbc.sql("SELECT id FROM artists WHERE lower(name) = lower(:n) LIMIT 1").param("n", artist.trim())
                            .query(String.class).optional()
                            .ifPresent(a -> counters.increment("ArtistSongs_" + a, "ACTIVE"));
                }
                try {
                    releaseMail.songReleased((String) j.get("title"), artist);
                } catch (RuntimeException e) {
                    log.warn("New release emails failed for song {}: {}", songId, e.getMessage());
                }
            }
        }

        set.put("status", "COMPLETED");
        set.put("current_stage", "COMPLETED");
        update(id, set);
        return null;
    }

    public void failed(String id, Map<String, Object> body) {
        Map<String, Object> j = job(id);
        Object reason = body == null || body.isEmpty() ? null : body.getOrDefault("reason", "Transcoding job failed");
        if ("COMPLETED".equals(j.get("status"))) {
            log.warn("Ignoring late failure callback for already COMPLETED job {}: {}", id, reason);
            return;
        }
        LocalDateTime now = now();
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("status", "FAILED");
        set.put("current_stage", "FAILED");
        set.put("failed_at", now);
        set.put("failure_reason", reason == null ? "Transcoding job failed" : String.valueOf(reason));
        LocalDateTime created = AdminJson.local(j.get("created_at"));
        if (created != null)
            set.put("total_duration_ms", ms(now, created));
        update(id, set);
    }

    // ---- helpers ----

    /**
     * Job ki values se (abhi DB me nahi bana) song - save-recommendation /
     * save-search ke liye.
     */
    static Song songFromJob(Map<String, Object> j) {
        Song s = new Song();
        s.setId((String) j.get("song_id"));
        s.setTitle((String) j.get("title"));
        s.setArtistName((String) j.get("artist_name"));
        s.setDuration(j.get("duration") == null ? 0 : ((Number) j.get("duration")).intValue());
        s.setSongKey((String) j.get("song_key"));
        s.setImageKey((String) j.get("image_key"));
        s.setVideoKey((String) j.get("video_key"));
        s.setFullVideoKey((String) j.get("full_video_key"));
        s.setPreviewStartTime((Integer) j.get("preview_start_time"));
        s.setPreviewEndTime((Integer) j.get("preview_end_time"));
        s.setIsFeatured(false);
        s.setLanguage((String) j.get("language"));
        s.setGenre((String) j.get("genre"));
        s.setAlbum((String) j.get("album"));
        s.setCountry(blank(j.get("country")) ? "India" : (String) j.get("country"));
        s.setLrclibId(j.get("lrclib_id") == null ? null : String.valueOf(j.get("lrclib_id")));
        s.setJobId((String) j.get("id"));
        s.setStatus(StatusEnum.ACTIVE);
        s.setTempo(dbl(j.get("tempo")));
        s.setEnergy(dbl(j.get("energy")));
        s.setValence(dbl(j.get("valence")));
        s.setDanceability(dbl(j.get("danceability")));
        s.setAcousticness(dbl(j.get("acousticness")));
        s.setInstrumentalness(dbl(j.get("instrumentalness")));
        s.setLiveness(dbl(j.get("liveness")));
        s.setSpeechiness(dbl(j.get("speechiness")));
        s.setLoudness(dbl(j.get("loudness")));
        s.setKey(j.get("key") instanceof Number n ? n.intValue() : null);
        s.setMode(j.get("mode") instanceof Number n ? n.intValue() : null);
        return s;
    }

    private void copyFeaturesToSong(Map<String, Object> j, String songId) {
        Map<String, Object> song = songRow(songId);
        if (song == null)
            return;
        Map<String, Object> s = new LinkedHashMap<>();
        for (String f : SONG_FEATURES) {
            Object v = j.get(f);
            if (v != null && !v.equals(song.get(f)))
                s.put(f, v);
        }
        if (!s.isEmpty())
            updateSong(songId, s);
    }

    /**
     * Job ke (null nahi) features song pe; null kabhi song ki pehle wali value nahi
     * mitata.
     */
    private static void songFeatures(Map<String, Object> s, Map<String, Object> j) {
        for (String f : SONG_FEATURES)
            if (j.get(f) != null)
                s.put(f, j.get(f));
    }

    private void putFeatures(Map<String, Object> set, Map<String, Object> source) {
        for (String f : FEATURES) {
            if (!source.containsKey(f))
                continue;
            Object v = source.get(f);
            set.put(quote(f), v == null ? null
                    : INT_FEATURES.contains(f) ? Integer.valueOf(((Number) v).intValue())
                            : Double.valueOf(((Number) v).doubleValue()));
        }
    }

    private void update(String id, Map<String, Object> set) {
        if (set.isEmpty())
            return;
        List<String> parts = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        int i = 0;
        for (Map.Entry<String, Object> e : set.entrySet()) {
            String p = "v" + i++;
            if (e.getKey().equals("audio_features")) {
                parts.add("audio_features = CAST(:" + p + " AS jsonb)");
                params.put(p, e.getValue() == null ? null : json.writeValueAsString(e.getValue()));
            } else {
                parts.add(e.getKey() + " = :" + p);
                params.put(p, e.getValue());
            }
        }
        jdbc.sql("UPDATE jobs SET " + String.join(", ", parts) + " WHERE id = :id").params(params).param("id", id)
                .update();
    }

    private void updateSong(String songId, Map<String, Object> set) {
        if (set.isEmpty())
            return;
        List<String> parts = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        int i = 0;
        for (Map.Entry<String, Object> e : set.entrySet()) {
            String p = "v" + i++;
            parts.add(quote(e.getKey()) + " = :" + p);
            params.put(p, e.getValue());
        }
        jdbc.sql("UPDATE songs SET " + String.join(", ", parts) + " WHERE id = :id").params(params).param("id", songId)
                .update();
    }

    private Map<String, Object> job(String id) {
        return jdbc.sql("SELECT * FROM jobs WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(AdminApiException::notFound);
    }

    private Map<String, Object> songRow(String id) {
        if (id == null)
            return null;
        return jdbc.sql("SELECT * FROM songs WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElse(null);
    }

    /** "key" Postgres me reserved word nahi, par safe rehne ke liye quote. */
    private static String quote(String col) {
        return col.equals("key") || col.equals("mode") ? "\"" + col + "\"" : col;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private static long ms(LocalDateTime to, LocalDateTime from) {
        return java.time.Duration.between(from, to).toMillis();
    }

    @SafeVarargs
    private static <T> T first(T... v) {
        for (T t : v)
            if (t != null)
                return t;
        return null;
    }

    private static boolean blank(Object o) {
        return o == null || String.valueOf(o).isEmpty();
    }

    private static boolean truthyInt(Object o) {
        return o instanceof Number n && n.intValue() != 0;
    }

    private static Object orEmpty(Object o) {
        return o == null ? "" : o;
    }

    private static Integer toInt(Object o) {
        if (o == null)
            return null;
        if (o instanceof Number n)
            return n.intValue();
        return (int) Double.parseDouble(String.valueOf(o));
    }

    private static Double dbl(Object o) {
        return o == null ? null : ((Number) o).doubleValue();
    }
}
