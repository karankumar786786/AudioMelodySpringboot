package me.one_org.melody.Admin.Songs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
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
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.UploadJobs;

/** Asli Postgres: songs list ke filters, edit (counters + ImageKit + engines), soft delete chain, upload job. */
@Testcontainers(disabledWithoutDocker = true)
class SongAdminServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    record Sent(String name, Map<String, Object> data, String id) {}

    final List<Sent> events = new ArrayList<>();
    EngineSync engines;
    ImageKit imageKit;
    SongAdminService service;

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
        jdbc.update("DELETE FROM playlist_songs");
        jdbc.update("DELETE FROM song_metadata");
        jdbc.update("DELETE FROM songs");
        jdbc.update("DELETE FROM jobs");
        jdbc.update("DELETE FROM delete_jobs");
        jdbc.update("DELETE FROM artists");
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status,
                                   genre, album, country, is_featured, job_id, created_at)
                VALUES ('s1','Alpha','Arijit',200,'k1','img1','Hindi','11','ACTIVE','Pop','A','India',false,'j1', now() - interval '3 day'),
                       ('s2','Beta','Badshah',180,'k2','img2','Hindi','0','ACTIVE','K-Pop','B','India',true,'j2', now() - interval '2 day'),
                       ('s3','Gone','X',100,'k3','img3','English','0','BLOCKED','Pop','C','USA',false,'j3', now())
                """);
        jdbc.update("INSERT INTO song_metadata (id, song_id, total_streams) VALUES ('m1','s1',500),('m2','s2',90)");
        jdbc.update("INSERT INTO artists (id, name, cover_image_key, status) VALUES "
                + "('a1','Arijit','c','ACTIVE'),('a2','Badshah','c','ACTIVE')");

        events.clear();
        Counters counters = new Counters(new PaginationMetaDataService(client));
        Pipeline pipeline = new Pipeline((name, data, id) -> events.add(new Sent(name, data, id)), client);
        engines = mock(EngineSync.class);
        imageKit = mock(ImageKit.class);
        service = new SongAdminService(client, counters, engines, imageKit, pipeline,
                new UploadJobs(client, pipeline));
    }

    private SongAdminService.Filters filters(String search, String status, String genre, String exact, String sort) {
        return new SongAdminService.Filters(search, status, genre, null, null, null, null, null, null, sort, exact);
    }

    @SuppressWarnings("unchecked")
    private List<String> ids(Map<String, Object> page) {
        return ((List<Map<String, Object>>) page.get("content")).stream().map(m -> (String) m.get("id")).toList();
    }

    @Test
    @SuppressWarnings("unchecked")
    void listFiltersSortsAndCounts() {
        // Default: sirf ACTIVE, naye pehle; bina filter total stored counter se
        Map<String, Object> all = service.list(0, 20, filters(null, null, null, null, null));
        assertThat(ids(all)).containsExactly("s2", "s1");
        assertThat(((Map<String, Object>) all.get("paginationMetaData")).get("totalCount")).isEqualTo(3L);

        assertThat(ids(service.list(0, 20, filters(null, null, null, null, "streams")))).containsExactly("s1", "s2");
        assertThat(ids(service.list(0, 20, filters(null, "ALL", null, null, null)))).containsExactly("s3", "s2", "s1");
        // genre "Pop" bina exact K-Pop bhi pakadta hai, exact sirf Pop
        assertThat(ids(service.list(0, 20, filters(null, null, "Pop", null, null)))).containsExactly("s2", "s1");
        assertThat(ids(service.list(0, 20, filters(null, null, "pop", "true", null)))).containsExactly("s1");

        Map<String, Object> searched = service.list(0, 20, filters("bad", null, null, null, null));
        assertThat(ids(searched)).containsExactly("s2");
        assertThat(((Map<String, Object>) searched.get("paginationMetaData")).get("totalCount")).isEqualTo(1L);
        assertThat(((Map<String, Object>) ((List<?>) searched.get("content")).get(0)).get("totalStreams")).isEqualTo(90L);
    }

    @Test
    void genresCountActiveSongs() {
        assertThat(service.genres(6)).containsExactly(
                Map.of("genre", "K-Pop", "count", 1L), Map.of("genre", "Pop", "count", 1L));
    }

    @Test
    void updateMovesCountersSwapsMediaAndSyncsEngines() {
        Map<String, Object> body = new HashMap<>();
        body.put("title", " Alpha 2 ");
        body.put("artistName", "Badshah");
        body.put("status", "blocked");
        body.put("imageKey", "img-new");
        body.put("genre", "");
        body.put("previewStartTime", -1);
        Map<String, Object> out = service.update("s1", body);

        assertThat(out.get("title")).isEqualTo("Alpha 2");
        assertThat(out.get("artistName")).isEqualTo("Badshah");
        assertThat(out.get("status")).isEqualTo("BLOCKED");
        assertThat(out.get("imageKey")).isEqualTo("img-new");
        assertThat(out.get("genre")).isNull();
        assertThat(out.get("previewStartTime")).isNull();
        verify(imageKit).delete("img1");
        verify(engines).song("s1");
        assertThat(counter("SongsEntity", "active_count")).isEqualTo(1L);
        // s3 pehle se BLOCKED tha, ab s1 bhi
        assertThat(counter("SongsEntity", "blocked_count")).isEqualTo(2L);
        // Artist ke songs = sirf ACTIVE: s1 ab Badshah ka hai par BLOCKED, isliye Arijit 0 aur Badshah sirf s2
        assertThat(counter("ArtistSongs_a1", "active_count")).isZero();
        assertThat(counter("ArtistSongs_a2", "active_count")).isEqualTo(1L);
    }

    @Test
    void deleteIsSoftAndStartsTheDeleteChain() {
        service.delete("s2");
        assertThat(jdbc.queryForObject("SELECT status FROM songs WHERE id = 's2'", String.class)).isEqualTo("DELETED");
        assertThat(counter("SongsEntity", "deleted_count")).isEqualTo(1L);
        Map<String, Object> job = jdbc.queryForMap("SELECT * FROM delete_jobs");
        assertThat(job.get("entity_id")).isEqualTo("s2");
        assertThat(job.get("status")).isEqualTo("PENDING");
        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("audio/delete.algolia");
            assertThat(e.id()).isEqualTo("del-" + job.get("id") + "-1");
            assertThat(e.data()).containsEntry("songKey", "k2").containsEntry("entityType", "SONG");
        });
        // Dobara delete = kuch nahi
        service.delete("s2");
        assertThat(events).hasSize(1);
    }

    @Test
    void createNeedsAFileAndQueuesTheJob() {
        assertThatThrownBy(() -> service.create(Map.of("title", "x")))
                .isInstanceOf(AdminApiException.class)
                .hasMessageContaining("tempSongKey");

        Map<String, Object> body = new HashMap<>(Map.of("title", "New", "artistName", "Arijit", "tempSongKey", "tmp/a.mp3",
                "clipStartMin", 1, "clipStartSec", "5", "previewStartTime", 30, "country", ""));
        Map<String, Object> out = service.create(body);
        String jobId = (String) out.get("jobId");
        Map<String, Object> job = jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", jobId);
        assertThat(job.get("status")).isEqualTo("PENDING");
        assertThat(job.get("current_stage")).isEqualTo("QUEUED");
        assertThat(job.get("clip_start_sec")).isEqualTo(65);
        assertThat(job.get("preview_start_time")).isEqualTo(30);
        assertThat(job.get("country")).isEqualTo("India");
        assertThat(job.get("language")).isEqualTo("English");
        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("audio/fetchjob");
            assertThat(e.id()).isEqualTo("job-" + jobId + "-0");
        });
    }

    @Test
    void reprocessCopiesTheSongAndFeaturedToggles() {
        Map<String, Object> out = service.reprocessVideo("s1", Map.of("tempVideoKey", "tmp/v.mp4", "clipEndSec", 40));
        Map<String, Object> job = jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", out.get("jobId"));
        assertThat(job.get("song_id")).isEqualTo("s1");
        assertThat(job.get("is_video_reprocess")).isEqualTo(true);
        assertThat(job.get("clip_end_sec")).isEqualTo(40);
        assertThat(job.get("lrclib_id")).isEqualTo("11");

        assertThat(service.featured("s1", null).get("isFeatured")).isEqualTo(true);
        assertThat(service.featured("s1", Map.of("featured", false)).get("isFeatured")).isEqualTo(false);
        assertThatThrownBy(() -> service.get("nope")).isInstanceOf(AdminApiException.class);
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
