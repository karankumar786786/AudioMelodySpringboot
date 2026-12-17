package me.one_org.melody.Admin.Jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.JobCleanup;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.S3Files;
import me.one_org.melody.Admin.Common.UploadJobs;
import me.one_org.melody.Admin.Dashboard.PipelineQueueService;

/** Asli Postgres: jobs page ka summary, filters, retry / recover media, failed jobs saaf karna, counters sync. */
@Testcontainers(disabledWithoutDocker = true)
class JobAdminServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    final List<String> events = new ArrayList<>();
    EngineSync engines;
    JobAdminService service;
    DeleteJobAdminService deleteJobs;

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
    void seed() {
        for (String t : List.of("songs", "jobs", "delete_jobs", "artists")) jdbc.update("DELETE FROM " + t);
        jdbc.update("""
                INSERT INTO jobs (id, title, artist_name, image_key, status, current_stage, song_id, transcoding_attempt,
                                  total_duration_ms, created_at)
                VALUES ('j1','Alpha','Arijit','i','COMPLETED','COMPLETED','s1',1,1000, now() - interval '3 hour'),
                       ('j2','Beta','Badshah','i','FAILED','TRANSCODING','s2',1,null, now() - interval '2 hour'),
                       ('j3','Gamma','Arijit','i','PROCESSING','TRANSCODING','s3',1,null, now() - interval '1 hour')
                """);
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id)
                VALUES ('s1','Alpha','Arijit',1,'k','i','hi','0','ACTIVE','j1'), ('s2','Beta','Badshah',1,'k','i','hi','0','ACTIVE','j2')
                """);
        jdbc.update("INSERT INTO artists (id, name, cover_image_key, status) VALUES ('a1','Arijit','c','ACTIVE')");
        jdbc.update("""
                INSERT INTO delete_jobs (id, entity_type, entity_id, entity_title, status, current_stage, attempt_count,
                                         max_attempts, created_at, updated_at)
                VALUES ('d1','SONG','sx','Old','FAILED','IMAGEKIT_DELETED',1,3, now(), now())
                """);
        events.clear();
        Counters counters = new Counters(new PaginationMetaDataService(client));
        Pipeline pipeline = new Pipeline((name, data, id) -> events.add(name + " " + id), client);
        engines = mock(EngineSync.class);
        S3Files s3 = new S3Files("ap-southeast-1", "", "temp", "prod") {
            @Override public void deleteObject(String key, String bucket) { }
            @Override public void deletePrefix(String prefix, String bucket) { }
        };
        PipelineQueueService queues = mock(PipelineQueueService.class);
        when(queues.summary()).thenReturn(Map.of("overallStatus", "HEALTHY"));
        JobCleanup cleanup = new JobCleanup(client, pipeline, engines, s3, mock(ImageKit.class), counters, "", "");
        service = new JobAdminService(client, queues, new UploadJobs(client, pipeline), cleanup, counters,
                new PaginationMetaDataService(client));
        deleteJobs = new DeleteJobAdminService(client, pipeline, service);
    }

    @Test
    @SuppressWarnings("unchecked")
    void summaryAndLists() {
        Map<String, Object> s = service.summary();
        assertThat(s).containsEntry("totalJobs", 3L).containsEntry("failed", 1L).containsEntry("avgTotalMs", 1000.0);
        assertThat((Map<String, Long>) s.get("stageBreakdown")).containsEntry("TRANSCODING", 2L).containsEntry("QUEUED", 0L);

        assertThat((List<?>) service.active(null, null)).hasSize(1);
        Map<String, Object> page = service.list("failed", null, null, 0, 20);
        assertThat((List<Map<String, Object>>) page.get("content")).extracting(m -> m.get("id")).containsExactly("j2");
        assertThat(service.list(null, null, "arij", 0, 20).get("paginationMetaData"))
                .isEqualTo(Map.of("totalCount", 2L, "activeCount", 2L, "blockedCount", 0, "deletedCount", 0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void retryAndRecoverRequeue() {
        JobAdminService.Result r = service.retry("j2");
        assertThat(r.status()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) r.body()).get("status")).isEqualTo("PENDING");
        assertThat(events).containsExactly("audio/fetchjob job-j2-2");

        r = service.recoverMedia("j2", Map.of("tempVideoKey", "tmp/v.mp4", "clipStartMin", 1));
        assertThat(jdbc.queryForMap("SELECT temp_video_key, clip_start_sec, transcoding_attempt FROM jobs WHERE id = 'j2'"))
                .containsEntry("temp_video_key", "tmp/v.mp4").containsEntry("clip_start_sec", 60).containsEntry("transcoding_attempt", 3);
    }

    @Test
    void deleteAllFailedRemovesJobAndHalfMadeSong() {
        assertThat(service.deleteAllFailed()).containsEntry("deletedCount", 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM jobs WHERE id = 'j2'", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM songs WHERE id = 's2'", Long.class)).isZero();
        verify(engines).removeSong("s2");
        assertThat(events).contains("audio/job.cancel null");
    }

    @Test
    @SuppressWarnings("unchecked")
    void syncMetadataRecountsEverything() {
        Map<String, Object> out = service.syncMetadata();
        assertThat((Map<String, Object>) out.get("JobsEntity")).containsEntry("totalCount", 3L).containsEntry("activeCount", 1L)
                .containsEntry("blockedCount", 1L).containsEntry("deletedCount", 1L);
        assertThat((Map<String, Object>) out.get("SongsEntity")).containsEntry("activeCount", 2L);
        assertThat(new PaginationMetaDataService(client).getMetaData("ArtistSongs_a1").getActiveCount()).isEqualTo(1L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteJobsListRetryAndRemove() {
        assertThat(deleteJobs.summary()).containsEntry("failed", 1L);
        assertThat((List<?>) deleteJobs.list("FAILED", null, "song", null, 0, 20).get("content")).hasSize(1);
        Map<String, Object> retried = deleteJobs.retry("d1");
        assertThat(retried).containsEntry("status", "PENDING").containsEntry("attemptCount", 2);
        assertThat(events).containsExactly("audio/delete.algolia del-d1-2");
        deleteJobs.delete("d1");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM delete_jobs", Long.class)).isZero();
    }
}
