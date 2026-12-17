package me.one_org.melody.Admin.Catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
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
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.UploadJobs;

/** Asli Postgres: issue summary + filters, resync ke baad jobs "saved", aur sirf FAILED jobs ka reprocess. */
@Testcontainers(disabledWithoutDocker = true)
class CatalogHealthServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    final List<String> events = new ArrayList<>();
    EngineSync engines;
    CatalogHealthService service;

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
        jdbc.update("DELETE FROM songs");
        jdbc.update("DELETE FROM jobs");
        // ok: sab theek; nogenre: genre khaali + index nahi; nolyrics: lyrics nahi, job FAILED
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id,
                                   genre, is_featured, tempo, energy, valence, danceability, created_at)
                VALUES ('ok','Fine','A',1,'k','i','hi','5','ACTIVE','j-ok','Pop',false,1,1,1,1, now() - interval '3 day'),
                       ('nogenre','NoGenre','B',1,'k','i','hi','6','ACTIVE','j-ng','',false,1,1,1,1, now() - interval '2 day'),
                       ('nolyrics','NoLyrics','C',1,'k','i','hi','0','ACTIVE','j-nl','Pop',false,1,1,1,1, now() - interval '1 day')
                """);
        jdbc.update("""
                INSERT INTO jobs (id, title, artist_name, image_key, song_key, status, current_stage, song_id,
                                  saved_in_search, saved_in_recommendation, transcoding_attempt, created_at)
                VALUES ('j-ok','Fine','A','i','k','COMPLETED','COMPLETED','ok',true,true,0, now()),
                       ('j-ng','NoGenre','B','i','k','COMPLETED','COMPLETED','nogenre',false,true,0, now()),
                       ('j-nl','NoLyrics','C','i','k','FAILED','TRANSCODING','nolyrics',true,true,2, now())
                """);
        events.clear();
        Counters counters = new Counters(new PaginationMetaDataService(client));
        Pipeline pipeline = new Pipeline((name, data, id) -> events.add(name + " " + id), client);
        engines = mock(EngineSync.class);
        service = new CatalogHealthService(client, engines, new UploadJobs(client, pipeline));
    }

    @Test
    @SuppressWarnings("unchecked")
    void summaryAndFilters() {
        Map<String, Object> all = service.health(null, null, null, null, null, null);
        Map<String, Object> summary = (Map<String, Object>) all.get("summary");
        assertThat(summary).containsEntry("missingGenre", 1L).containsEntry("missingLyrics", 1L)
                .containsEntry("notIndexed", 1L).containsEntry("songsWithIssues", 2L).containsEntry("totalSongs", 3L);
        List<Map<String, Object>> content = (List<Map<String, Object>>) all.get("content");
        assertThat(content).extracting(m -> m.get("id")).containsExactly("nolyrics", "nogenre");
        assertThat(content.get(1).get("issues")).isEqualTo(List.of("missingGenre", "notIndexed"));

        Map<String, Object> both = service.health("0", "10", "missingGenre,notIndexed", "all", null, null);
        assertThat(both.get("totalElements")).isEqualTo(1L);
        assertThat(service.health("0", "10", "missingLyrics", null, null, "nolyr").get("totalElements")).isEqualTo(1L);

        assertThatThrownBy(() -> service.health(null, null, "bogus", null, null, null))
                .isInstanceOf(AdminApiException.class).hasMessageContaining("Unknown issue");
        assertThatThrownBy(() -> service.health("x", null, null, null, null, null)).isInstanceOf(AdminApiException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void resyncMarksJobsSaved() {
        when(engines.pushSongs(anyList(), anyBoolean(), anyBoolean()))
                .thenReturn(new EngineSync.PushResult(1, null, Map.of()));
        CatalogHealthService.HttpResult r = service.resync(Map.of("songIds", List.of("nogenre", "missing"), "targets", List.of("algolia")));
        assertThat(r.status()).isEqualTo(HttpStatus.OK);
        assertThat(r.body()).containsEntry("requested", 2).containsEntry("algolia", 1);
        assertThat((List<?>) r.body().get("skipped")).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT saved_in_search FROM jobs WHERE id = 'j-ng'", Boolean.class)).isTrue();

        when(engines.pushSongs(anyList(), anyBoolean(), anyBoolean()))
                .thenReturn(new EngineSync.PushResult(null, null, Map.of("recombee", "down")));
        assertThat(service.resync(Map.of("songIds", List.of("ok"))).status()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThatThrownBy(() -> service.resync(Map.of("songIds", List.of()))).isInstanceOf(AdminApiException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void reprocessOnlyRetriesFailedJobs() {
        Map<String, Object> out = service.reprocess(Map.of("songIds", List.of("nolyrics", "ok", "ghost")));
        assertThat((List<Map<String, Object>>) out.get("queued")).containsExactly(Map.of("songId", "nolyrics", "jobId", "j-nl"));
        assertThat((List<?>) out.get("skipped")).hasSize(2);
        Map<String, Object> job = jdbc.queryForMap("SELECT status, transcoding_attempt FROM jobs WHERE id = 'j-nl'");
        assertThat(job).containsEntry("status", "PENDING").containsEntry("transcoding_attempt", 3);
        assertThat(events).containsExactly("audio/fetchjob job-j-nl-3");
    }
}
