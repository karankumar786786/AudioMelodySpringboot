package me.one_org.melody.Admin.Common;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import lombok.extern.slf4j.Slf4j;

/**
 * Upload job ko poori tarah hatana (Django JobDetailView.delete / JobDeleteAllFailedView jaisa):
 * Inngest cancel + audioProcessing cleanup, Algolia / Recombee, S3 temp + production files, ImageKit,
 * aadha bana song (counters ke saath), phir job row.
 */
@Component
@Slf4j
public class JobCleanup {

    private final JdbcClient jdbc;
    private final Pipeline pipeline;
    private final EngineSync engines;
    private final S3Files s3;
    private final ImageKit imageKit;
    private final Counters counters;
    private final String audioProcessingUrl;
    private final String audioProcessingKey;
    private final RestClient http;

    public JobCleanup(JdbcClient jdbc, Pipeline pipeline, EngineSync engines, S3Files s3, ImageKit imageKit,
                      Counters counters,
                      @Value("${AUDIO_PROCESSING_URL:http://localhost:5010}") String audioProcessingUrl,
                      @Value("${AUDIO_PROCESSING_API_KEY:}") String audioProcessingKey) {
        this.jdbc = jdbc;
        this.pipeline = pipeline;
        this.engines = engines;
        this.s3 = s3;
        this.imageKit = imageKit;
        this.counters = counters;
        this.audioProcessingUrl = audioProcessingUrl == null ? "" : audioProcessingUrl.trim().replaceAll("/+$", "");
        this.audioProcessingKey = audioProcessingKey == null ? "" : audioProcessingKey.trim();
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(2));
        f.setReadTimeout(Duration.ofSeconds(2));
        this.http = RestClient.builder().requestFactory(f).build();
    }

    /** Job (row) ko har jagah se saaf karo. full=true: production S3 prefixes bhi (single delete); bulk me sirf temp. */
    public void purge(Map<String, Object> job, boolean full) {
        String jobId = (String) job.get("id");
        String songId = (String) job.get("song_id");
        cancel(job);
        if (songId != null && !songId.isBlank()) engines.removeSong(songId);

        s3.deleteObject((String) job.get("temp_song_key"), s3.tempBucket());
        s3.deleteObject((String) job.get("temp_video_key"), s3.tempBucket());
        if (full) {
            if (songId != null && !songId.isBlank()) {
                for (String bucket : List.of(s3.tempBucket(), s3.productionBucket())) {
                    s3.deletePrefix("audios/" + songId, bucket);
                    s3.deletePrefix("videos/" + songId, bucket);
                }
            }
            s3.deletePrefix((String) job.get("song_key"), s3.productionBucket());
            s3.deletePrefix((String) job.get("full_video_key"), s3.productionBucket());
        }
        imageKit.delete((String) job.get("image_key"));
        imageKit.delete((String) job.get("video_key"));

        if (songId != null && !songId.isBlank()) removeSongRow(songId, full);
        counters.decrement("JobsEntity", (String) job.get("status"));
        jdbc.sql("DELETE FROM jobs WHERE id = :id").param("id", jobId).update();
    }

    /** Song row aur uske counters (artist, playlists) hatao. adjustPlaylists: playlists ka total_songs bhi -1. */
    public void removeSongRow(String songId, boolean adjustPlaylists) {
        Map<String, Object> song = jdbc.sql("SELECT status, artist_name FROM songs WHERE id = :id").param("id", songId)
                .query().listOfRows().stream().findFirst().orElse(null);
        if (song == null) return;
        String status = song.get("status") == null ? "ACTIVE" : (String) song.get("status");
        List<String> playlists = jdbc.sql("SELECT playlist_id FROM playlist_songs WHERE song_id = :id").param("id", songId)
                .query(String.class).list();
        for (String pl : playlists) {
            if (adjustPlaylists) {
                jdbc.sql("UPDATE playlists SET total_songs = greatest(0, coalesce(total_songs, 0) - 1) WHERE id = :p")
                        .param("p", pl).update();
            }
            counters.decrement("PlaylistSongs_" + pl, status);
        }
        jdbc.sql("DELETE FROM playlist_songs WHERE song_id = :id").param("id", songId).update();
        jdbc.sql("DELETE FROM song_metadata WHERE song_id = :id").param("id", songId).update();
        jdbc.sql("DELETE FROM songs WHERE id = :id").param("id", songId).update();
        counters.decrement("SongsEntity", status);
        String artist = (String) song.get("artist_name");
        if (artist != null && !artist.isBlank()) {
            jdbc.sql("SELECT id FROM artists WHERE lower(name) = lower(:n) LIMIT 1").param("n", artist.trim())
                    .query(String.class).optional().ifPresent(a -> counters.decrement("ArtistSongs_" + a, status));
        }
        engines.evict("songs", songId);
    }

    /** Inngest ko cancel event aur audioProcessing ko cleanup (temp files / chal raha ffmpeg). */
    public void cancel(Map<String, Object> job) {
        String jobId = (String) job.get("id");
        pipeline.cancelJob(jobId);
        if (audioProcessingUrl.isEmpty()) return;
        Map<String, Object> body = new HashMap<>();
        body.put("songId", job.get("song_id"));
        body.put("tempSongKey", job.get("temp_song_key"));
        body.put("tempVideoKey", job.get("temp_video_key"));
        body.put("songKey", job.get("song_key"));
        body.put("fullVideoKey", job.get("full_video_key"));
        try {
            var req = http.post().uri(audioProcessingUrl + "/api/jobs/{id}/cleanup", jobId).body(body);
            if (!audioProcessingKey.isEmpty()) req = req.header("X-API-KEY", audioProcessingKey);
            req.retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("audioProcessing cleanup for job {} failed: {}", jobId, e.getMessage());
        }
    }
}
