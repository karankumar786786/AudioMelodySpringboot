package me.one_org.melody.Admin.Webhooks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.DeleteJobProgress;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.JobCleanup;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.S3Files;
import me.one_org.melody.Admin.Common.UploadJobs;
import me.one_org.melody.Events.Kafka.OutboxWriter;

/**
 * Asli Postgres: upload job ka poora raasta (started -> transcoded -> recommendation -> search -> finalize),
 * reprocess, failure, aur delete chain (search -> ... -> hard delete) jaise audioProcessing chalata hai.
 */
@Testcontainers(disabledWithoutDocker = true)
class PipelineWebhooksIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    final List<String> events = new ArrayList<>();
    Counters counters;
    Pipeline pipeline;
    UploadJobs uploads;
    EngineSync engines;
    S3Files s3;
    ImageKit imageKit;
    OutboxWriter outbox;
    JobWebhookService jobs;
    DeleteWebhookService deletes;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        client = JdbcClient.create(ds);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        for (String t : List.of("playlist_songs", "song_metadata", "songs", "jobs", "delete_jobs", "playlists",
                "artist_follow_events", "artists", "users")) {
            jdbc.update("DELETE FROM " + t);
        }
        jdbc.update("INSERT INTO artists (id, name, cover_image_key, status) VALUES ('a1','Arijit','c','ACTIVE')");
        jdbc.update("INSERT INTO users (id, user_name, email, status) VALUES ('u1','fan','fan@x.com','ACTIVE')");
        jdbc.update("INSERT INTO artist_follow_events (id, user_id, artist_id, event_type, created_at) VALUES ('f1','u1','a1','FOLLOW', now())");

        events.clear();
        counters = new Counters(new PaginationMetaDataService(client));
        pipeline = new Pipeline((name, data, id) -> events.add(name + " " + id), client);
        uploads = new UploadJobs(client, pipeline);
        engines = mock(EngineSync.class);
        s3 = new S3FilesStub();
        imageKit = mock(ImageKit.class);
        outbox = mock(OutboxWriter.class);
        jobs = new JobWebhookService(client, counters, engines, s3, imageKit, new NewReleaseMail(client, outbox, true));
        JobCleanup cleanup = new JobCleanup(client, pipeline, engines, s3, imageKit, counters, "", "");
        deletes = new DeleteWebhookService(client, counters, engines, imageKit, cleanup);
    }

    /** S3 bina network: deletes yaad rakho. */
    static class S3FilesStub extends S3Files {
        final List<String> deleted = new ArrayList<>();
        S3FilesStub() { super("ap-south-1", "", "temp", "prod"); }
        @Override public void deleteObject(String key, String bucket) { if (key != null) deleted.add(bucket + ":" + key); }
        @Override public void deletePrefix(String prefix, String bucket) { if (prefix != null) deleted.add(bucket + ":" + prefix + "/*"); }
    }

    private String newJob() {
        return uploads.create(new UploadJobs.Spec("Tum Hi Ho", "Arijit", "tmp/a.mp3", null, null, null, 10, 40, "img", null,
                "Hindi", "77", "Pop", "Aashiqui", "India", "song-1", false, false));
    }

    @Test
    void uploadPipelineCreatesTheSong() {
        String id = newJob();
        jobs.transcodingStarted(id, Map.of("processingId", "p-1"));
        Map<String, Object> job = jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", id);
        assertThat(job).containsEntry("status", "PROCESSING").containsEntry("current_stage", "TRANSCODING")
                .containsEntry("transcoding_id", "p-1").containsEntry("transcoding_attempt", 1);

        assertThatThrownBy(() -> jobs.transcoded(id, Map.of())).isInstanceOf(AdminApiException.class);
        jobs.transcoded(id, Map.of("songKey", "audios/song-1/master.m3u8", "duration", 245,
                "audioFeatures", Map.of("tempo", 92.5, "energy", 0.4, "valence", 0.3, "danceability", 0.5, "key", 4)));
        job = jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", id);
        assertThat(job).containsEntry("current_stage", "RECOMMENDATION_INDEXING").containsEntry("duration", 245)
                .containsEntry("tempo", 92.5).containsEntry("key", 4).containsEntry("transcoded", true);
        assertThat(jobs.detail(id).get("audioFeatures")).isInstanceOf(Map.class);

        jobs.saveRecommendation(id);
        verify(engines).pushRecommendation(any());
        assertThat(jobs.saveSearch(id)).containsEntry("status", "indexed").containsEntry("songId", "song-1");
        verify(engines).pushSearch(any());

        assertThat(jobs.finalizeJob(id)).isNull();
        Map<String, Object> song = jdbc.queryForMap("SELECT * FROM songs WHERE id = 'song-1'");
        assertThat(song).containsEntry("status", "ACTIVE").containsEntry("job_id", id).containsEntry("duration", 245)
                .containsEntry("tempo", 92.5).containsEntry("key", 4).containsEntry("preview_start_time", 10);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM song_metadata WHERE song_id = 'song-1'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, id)).isEqualTo("COMPLETED");
        assertThat(((S3FilesStub) s3).deleted).contains("temp:tmp/a.mp3");
        assertThat(counter("SongsEntity", "active_count")).isEqualTo(1L);
        assertThat(counter("ArtistSongs_a1", "active_count")).isEqualTo(1L);
        verify(engines).song("song-1");
        // Follower ko new release email (outbox)
        verify(outbox).write(anyString(), anyString(), any());

        // Dobara finalize = kuch nahi badalta
        assertThat(jobs.finalizeJob(id)).containsEntry("status", "already_completed");
        assertThat(counter("SongsEntity", "active_count")).isEqualTo(1L);
    }

    @Test
    void audioReprocessSwapsTheMediaOnTheSong() {
        String first = newJob();
        jobs.transcoded(first, Map.of("songKey", "audios/song-1/v1", "duration", 200));
        jobs.finalizeJob(first);

        Map<String, Object> song = jdbc.queryForMap("SELECT * FROM songs WHERE id = 'song-1'");
        String re = uploads.create(UploadJobs.fromSong(song, "tmp/b.mp3", null, null, null, true, false));
        jobs.transcoded(re, Map.of("songKey", "audios/song-1/v2", "duration", 210, "tempo", 120.0));
        assertThat(jdbc.queryForObject("SELECT current_stage FROM jobs WHERE id = ?", String.class, re)).isEqualTo("FINALIZING");
        jobs.finalizeJob(re);
        song = jdbc.queryForMap("SELECT * FROM songs WHERE id = 'song-1'");
        assertThat(song).containsEntry("song_key", "audios/song-1/v2").containsEntry("duration", 210).containsEntry("tempo", 120.0);
        assertThat(((S3FilesStub) s3).deleted).contains("prod:audios/song-1/v1/*");
        // Reprocess naya song nahi ginta, aur release mail ek hi baar (pehle upload pe)
        assertThat(counter("SongsEntity", "active_count")).isEqualTo(1L);
        verify(outbox).write(anyString(), anyString(), any());
    }

    @Test
    void failedRecordsTheReason() {
        String id = newJob();
        jobs.failed(id, Map.of("reason", "ffmpeg exploded"));
        Map<String, Object> job = jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", id);
        assertThat(job).containsEntry("status", "FAILED").containsEntry("failure_reason", "ffmpeg exploded");
        assertThatThrownBy(() -> jobs.saveSearch("nope")).isInstanceOf(AdminApiException.class);
    }

    @Test
    void failedDoesNotOverwriteCompletedJob() {
        String id = newJob();
        jobs.transcoded(id, Map.of("songKey", "audios/song-1", "duration", 100));
        jobs.finalizeJob(id);

        jobs.failed(id, Map.of("reason", "NoSuchKey: late duplicate retry"));

        Map<String, Object> job = jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", id);
        assertThat(job).containsEntry("status", "COMPLETED").containsEntry("current_stage", "COMPLETED");
        assertThat(job.get("failure_reason")).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteChainHardDeletesTheSong() {
        String id = newJob();
        jobs.transcoded(id, Map.of("songKey", "k", "duration", 100));
        jobs.finalizeJob(id);
        jdbc.update("INSERT INTO playlists (id, name, cover_image_key, status, total_songs) VALUES ('p1','Mix','c','ACTIVE',1)");
        jdbc.update("INSERT INTO playlist_songs (playlist_id, song_id) VALUES ('p1','song-1')");
        jdbc.update("UPDATE songs SET status = 'DELETED' WHERE id = 'song-1'");

        Map<String, Object> entity = new HashMap<>(Map.of("entityType", "SONG", "entityId", "song-1", "entityTitle", "Tum Hi Ho"));
        String deleteJobId = pipeline.startDelete(entity);
        assertThat(events).contains("audio/delete.algolia del-" + deleteJobId + "-1");

        deletes.deleteSearch("song", "song-1", deleteJobId);
        verify(engines).removeFromSearch("song-1");
        assertThat(jdbc.queryForObject("SELECT status FROM delete_jobs WHERE id = ?", String.class, deleteJobId)).isEqualTo("IN_PROGRESS");
        deletes.deleteRecommendation("SONG", "song-1", deleteJobId);
        verify(engines).removeSong("song-1");
        deletes.deleteImageKit("SONG", "song-1", null);   // bina id: entity ka sabse naya job
        verify(imageKit).delete("img");
        deletes.deleteS3("SONG", "song-1", deleteJobId);
        deletes.hardDelete("SONG", "song-1", deleteJobId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM songs", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM jobs", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT total_songs FROM playlists WHERE id = 'p1'", Integer.class)).isZero();
        Map<String, Object> dj = jdbc.queryForMap("SELECT * FROM delete_jobs WHERE id = ?", deleteJobId);
        assertThat(dj).containsEntry("status", "COMPLETED").containsEntry("current_stage", "COMPLETED");
        Map<String, Object> dto = DeleteJobProgress.toDto(dj);
        assertThat((List<Map<String, Object>>) dto.get("stages")).extracting(s -> s.get("status"))
                .containsOnly("COMPLETED");

        // failed callback bina job ke kuch nahi todta
        deletes.failed("SONG", "ghost", null, Map.of());
        verify(engines, never()).removeSong(eq("ghost"));
    }

    /** Counts ab seedha source tables se gine jaate hain (alag counter table nahi rahi). */
    private long counter(String entity, String column) {
        String key = switch (column) {
            case "total_count" -> "totalCount";
            case "active_count" -> "activeCount";
            case "blocked_count" -> "blockedCount";
            default -> "deletedCount";
        };
        return (long) Counters.json(new PaginationMetaDataService(JdbcClient.create(jdbc)).getMetaData(entity)).get(key);
    }
}
