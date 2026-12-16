package me.one_org.melody.Admin.Common;

import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Naya upload job (jobs table) banao aur pipeline ko bhejo - naya song, audio / video reprocess, recover media.
 * Song khud baad me finalize webhook banata / badalta hai.
 */
@Component
public class UploadJobs {

    /** Job ki values (null = column khaali). */
    public record Spec(String title, String artistName, String tempSongKey, String tempVideoKey,
                       Integer clipStartSec, Integer clipEndSec, Integer previewStartTime, Integer previewEndTime,
                       String imageKey, String videoKey, String language, String lrclibId, String genre, String album,
                       String country, String songId, boolean audioReprocess, boolean videoReprocess) {}

    private final JdbcClient jdbc;
    private final Counters counters;
    private final Pipeline pipeline;

    public UploadJobs(JdbcClient jdbc, Counters counters, Pipeline pipeline) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.pipeline = pipeline;
    }

    /** Job PENDING / QUEUED banao, ginti badhao, Inngest ko bhejo. Job id lautao. */
    public String create(Spec s) {
        String jobId = UUID.randomUUID().toString();
        jdbc.sql("""
                INSERT INTO jobs (id, title, artist_name, temp_song_key, temp_video_key, clip_start_sec, clip_end_sec,
                                  preview_start_time, preview_end_time, image_key, video_key, language, lrclib_id, genre,
                                  album, country, song_id, transcoding_attempt, transcoded, saved_in_search,
                                  saved_in_recommendation, is_audio_reprocess, is_video_reprocess, status, current_stage,
                                  created_at)
                VALUES (:id, :title, :artist, :tempSong, :tempVideo, :clipStart, :clipEnd, :pStart, :pEnd, :image, :video,
                        :lang, :lrc, :genre, :album, :country, :songId, 0, false, false, false, :audio, :videoRe,
                        'PENDING', 'QUEUED', CURRENT_TIMESTAMP)
                """)
                .param("id", jobId).param("title", s.title()).param("artist", s.artistName())
                .param("tempSong", s.tempSongKey()).param("tempVideo", s.tempVideoKey())
                .param("clipStart", s.clipStartSec()).param("clipEnd", s.clipEndSec())
                .param("pStart", s.previewStartTime()).param("pEnd", s.previewEndTime())
                .param("image", s.imageKey()).param("video", s.videoKey())
                .param("lang", s.language()).param("lrc", s.lrclibId()).param("genre", s.genre())
                .param("album", s.album()).param("country", s.country()).param("songId", s.songId())
                .param("audio", s.audioReprocess()).param("videoRe", s.videoReprocess())
                .update();
        counters.incrementJob();
        pipeline.startAudioJob(jobId, 0);
        return jobId;
    }

    /** Pehle se bane song ki info se reprocess / recover wala Spec. */
    public static Spec fromSong(Map<String, Object> song, String tempSongKey, String tempVideoKey,
                                Integer clipStart, Integer clipEnd, boolean audio, boolean video) {
        Object lrc = song.get("lrclib_id");
        Object country = song.get("country");
        return new Spec((String) song.get("title"), (String) song.get("artist_name"), tempSongKey, tempVideoKey,
                clipStart, clipEnd, (Integer) song.get("preview_start_time"), (Integer) song.get("preview_end_time"),
                (String) song.get("image_key"), (String) song.get("video_key"), (String) song.get("language"),
                lrc == null || String.valueOf(lrc).isEmpty() ? "0" : String.valueOf(lrc),
                (String) song.get("genre"), (String) song.get("album"),
                country == null || String.valueOf(country).isEmpty() ? "India" : String.valueOf(country),
                (String) song.get("id"), audio, video);
    }

    /**
     * Job ko shuru wali state me laao (PENDING / QUEUED, purane timestamps / flags saaf, attempt +1) aur dobara bhejo.
     * Bhejna fail ho to job phir FAILED. true = bhej diya.
     */
    public boolean requeue(String jobId) {
        String old = jdbc.sql("SELECT status FROM jobs WHERE id = :id").param("id", jobId).query(String.class).single();
        jdbc.sql("""
                UPDATE jobs SET status = 'PENDING', current_stage = 'QUEUED', failure_reason = NULL, failed_at = NULL,
                       completed_at = NULL, transcoding_started_at = NULL, transcoded_at = NULL,
                       recommendation_saved_at = NULL, search_saved_at = NULL, transcoding_duration_ms = NULL,
                       recommendation_duration_ms = NULL, search_duration_ms = NULL, finalize_duration_ms = NULL,
                       total_duration_ms = NULL, transcoded = false, saved_in_search = false,
                       saved_in_recommendation = false, transcoding_attempt = coalesce(transcoding_attempt, 0) + 1
                 WHERE id = :id
                """).param("id", jobId).update();
        counters.transitionJob(old, "PENDING");
        Integer attempt = jdbc.sql("SELECT transcoding_attempt FROM jobs WHERE id = :id").param("id", jobId)
                .query(Integer.class).single();
        if (pipeline.startAudioJob(jobId, attempt)) return true;
        jdbc.sql("""
                UPDATE jobs SET status = 'FAILED', current_stage = 'FAILED',
                       failure_reason = 'Failed to dispatch retry event to Inngest orchestrator', failed_at = CURRENT_TIMESTAMP
                 WHERE id = :id
                """).param("id", jobId).update();
        counters.transitionJob("PENDING", "FAILED");
        return false;
    }
}
