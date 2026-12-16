package me.one_org.melody.Admin.Common;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Admin API ke JSON shapes - Django serializers jaise hi camelCase keys, taaki admin website bina badle chale.
 * Rows JdbcClient se Map (snake_case columns) me aati hain.
 */
public final class AdminJson {

    /** Django serializers ka DateTimeField format. */
    private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private AdminJson() {}

    /** SongSerializer: songs row (+ total_streams column, na ho to 0). */
    public static Map<String, Object> song(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id"));
        m.put("title", r.get("title"));
        m.put("artistName", r.get("artist_name"));
        m.put("duration", r.get("duration"));
        m.put("songKey", r.get("song_key"));
        m.put("imageKey", r.get("image_key"));
        m.put("videoKey", r.get("video_key"));
        m.put("fullVideoKey", r.get("full_video_key"));
        m.put("previewStartTime", r.get("preview_start_time"));
        m.put("previewEndTime", r.get("preview_end_time"));
        m.put("isFeatured", Boolean.TRUE.equals(r.get("is_featured")));
        m.put("language", r.get("language"));
        m.put("genre", r.get("genre"));
        m.put("album", r.get("album"));
        m.put("country", r.get("country"));
        m.put("lrclibId", r.get("lrclib_id"));
        m.put("status", r.get("status"));
        m.put("totalStreams", r.get("total_streams") == null ? 0L : ((Number) r.get("total_streams")).longValue());
        m.put("jobId", r.get("job_id"));
        m.put("createdAt", seconds(r.get("created_at")));
        return m;
    }

    /** JobSerializer: jobs row. */
    public static Map<String, Object> job(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id"));
        m.put("title", r.get("title"));
        m.put("artistName", r.get("artist_name"));
        m.put("duration", r.get("duration"));
        m.put("imageKey", r.get("image_key"));
        m.put("songKey", r.get("song_key"));
        m.put("videoKey", r.get("video_key"));
        m.put("fullVideoKey", r.get("full_video_key"));
        m.put("clipStartSec", r.get("clip_start_sec"));
        m.put("clipEndSec", r.get("clip_end_sec"));
        m.put("previewStartTime", r.get("preview_start_time"));
        m.put("previewEndTime", r.get("preview_end_time"));
        m.put("language", r.get("language"));
        m.put("genre", r.get("genre"));
        m.put("album", r.get("album"));
        m.put("country", r.get("country"));
        m.put("status", r.get("status"));
        m.put("currentStage", r.get("current_stage"));
        m.put("transcodingAttempt", r.get("transcoding_attempt"));
        m.put("isVideoReprocess", Boolean.TRUE.equals(r.get("is_video_reprocess")));
        m.put("isAudioReprocess", Boolean.TRUE.equals(r.get("is_audio_reprocess")));
        for (String f : new String[] {"tempo", "danceability", "energy", "valence", "acousticness",
                "instrumentalness", "liveness", "speechiness", "loudness", "key", "mode"}) {
            m.put(f, r.get(f));
        }
        m.put("audioFeatures", jsonb(r.get("audio_features")));
        m.put("createdAt", seconds(r.get("created_at")));
        return m;
    }

    /** Django format_paginated_response: {content, page, size, paginationMetaData}. */
    public static Map<String, Object> page(java.util.List<?> content, int page, int size, Map<String, Object> meta) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("content", content);
        m.put("page", page);
        m.put("size", size);
        m.put("paginationMetaData", meta);
        return m;
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** jsonb column (PGobject / String) -> Map / List; null -> null. Driver object kabhi seedha JSON me na jaaye. */
    public static Object jsonb(Object v) {
        if (v == null) return null;
        if (v instanceof Map<?, ?> || v instanceof java.util.List<?>) return v;
        String text = String.valueOf(v);   // PGobject.toString() = JSON text
        if (text == null || text.equals("null")) return null;
        try {
            return JSON.readValue(text, Object.class);
        } catch (RuntimeException e) {
            return text;
        }
    }

    /** "2026-11-20T10:00:00" (Django format, bina fraction / zone). */
    public static String seconds(Object ts) {
        LocalDateTime t = local(ts);
        return t == null ? null : t.format(SECONDS);
    }

    /** Python isoformat() jaisa (naive timestamps, fraction ke saath). */
    public static String iso(Object ts) {
        LocalDateTime t = local(ts);
        return t == null ? null : t.toString();
    }

    /** timestamptz -> Python isoformat jaisa UTC ("2026-11-20T10:00:00.123+00:00"). */
    public static String isoTz(Object ts) {
        if (ts == null) return null;
        java.time.OffsetDateTime t;
        if (ts instanceof Timestamp x) t = x.toInstant().atOffset(java.time.ZoneOffset.UTC);
        else if (ts instanceof OffsetDateTime x) t = x.withOffsetSameInstant(java.time.ZoneOffset.UTC);
        else if (ts instanceof java.time.Instant x) t = x.atOffset(java.time.ZoneOffset.UTC);
        else if (ts instanceof LocalDateTime x) t = x.atOffset(java.time.ZoneOffset.UTC);
        else return String.valueOf(ts);
        return t.toLocalDateTime() + "+00:00";
    }

    public static LocalDateTime local(Object ts) {
        if (ts == null) return null;
        if (ts instanceof Timestamp t) return t.toLocalDateTime();
        if (ts instanceof LocalDateTime t) return t;
        if (ts instanceof OffsetDateTime t) return t.toLocalDateTime();
        return null;
    }
}
