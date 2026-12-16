package me.one_org.melody.Admin.Dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Entity.PaginationMetaData;
import me.one_org.melody.Services.General.PaginationMetaDataService;

/** Asli Postgres (saari migrations): dashboard ke counters, top songs, sign-ups, catalog issues aur search. */
@Testcontainers(disabledWithoutDocker = true)
class DashboardServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    @BeforeAll
    static void seed() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        client = JdbcClient.create(ds);
        // 2 healthy-ish songs + 1 missing genre; s1 ka job indexed hai
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id,
                                   genre, is_featured, tempo, energy, valence, danceability, created_at)
                VALUES ('s1','Alpha','Arijit',200,'k','i','hi','11','ACTIVE','j1','Pop',true,1,1,1,1, now() - interval '2 day'),
                       ('s2','Beta','Badshah',180,'k','i','hi','12','ACTIVE','j2','',false,1,1,1,1, now() - interval '1 day'),
                       ('s3','Gone','X',100,'k','i','hi','0','INACTIVE','j3','Pop',false,null,null,null,null, now())
                """);
        jdbc.update("""
                INSERT INTO jobs (id, title, artist_name, image_key, song_key, status, current_stage, song_id,
                                  saved_in_search, saved_in_recommendation, created_at)
                VALUES ('j1','Alpha','Arijit','i','k','COMPLETED','COMPLETED','s1',true,true, now() - interval '2 day'),
                       ('j2','Beta','Badshah','i','k','FAILED','TRANSCODING','s2',false,false, now() - interval '1 day')
                """);
        jdbc.update("INSERT INTO song_metadata (id, song_id, total_streams) VALUES ('m1','s1',500),('m2','s2',90)");
        jdbc.update("""
                INSERT INTO users (id, user_name, email, created_at) VALUES
                  ('u1','a','a@x.com', TIMESTAMP '2026-08-03'), ('u2','b','b@x.com', TIMESTAMP '2026-08-20'),
                  ('u3','c','c@x.com', TIMESTAMP '2026-09-01')
                """);
        jdbc.update("INSERT INTO admin_users (id, email, role) VALUES ('ad1','boss@x.com','SUPER_ADMIN'),('ad2','two@x.com','ADMIN')");
        jdbc.update("INSERT INTO artists (id, name, about, cover_image_key, status) VALUES ('a1','Arijit Singh','x','c','ACTIVE')");
    }

    private DashboardService service() {
        PaginationMetaDataService pagination = mock(PaginationMetaDataService.class);
        when(pagination.getMetaData(anyString())).thenReturn(new PaginationMetaData("p", "X", 3, 2, 1, 0, null));
        PipelineQueueService queues = mock(PipelineQueueService.class);
        when(queues.summary()).thenReturn(Map.of("overallStatus", "HEALTHY"));
        SystemHealthService health = mock(SystemHealthService.class);
        when(health.health()).thenReturn(Map.of());
        return new DashboardService(client, pagination, queues, health);
    }

    @Test
    @SuppressWarnings("unchecked")
    void statsMatchTheDjangoFields() {
        Map<String, Object> d = service().stats();
        assertThat(d.get("totalSongs")).isEqualTo(3L);
        assertThat(d.get("featuredSongs")).isEqualTo(1L);
        assertThat(d.get("totalStreams")).isEqualTo(590L);
        assertThat(d.get("totalJobs")).isEqualTo(2L);
        assertThat(d.get("failedJobs")).isEqualTo(1L);
        assertThat(d.get("completedJobs")).isEqualTo(1L);
        assertThat(d.get("adminCount")).isEqualTo(2L);
        assertThat(d.get("superAdminCount")).isEqualTo(1L);

        List<Map<String, Object>> top = (List<Map<String, Object>>) d.get("topSongs");
        assertThat(top).extracting(t -> t.get("id")).containsExactly("s1", "s2");
        assertThat(((Map<String, Object>) d.get("mostPlayedSong")).get("streams")).isEqualTo(500L);

        assertThat((List<Map<String, Object>>) d.get("signupsByMonth"))
                .containsExactly(Map.of("month", "2026-08", "count", 2L), Map.of("month", "2026-09", "count", 1L));

        // s2: genre khaali + job indexed nahi; s1 theek; s3 inactive (gina nahi jaata)
        assertThat(d.get("catalogIssueCount")).isEqualTo(1L);

        List<Map<String, Object>> recentSongs = (List<Map<String, Object>>) d.get("recentSongs");
        assertThat(recentSongs.get(0).get("id")).isEqualTo("s2");
        assertThat(recentSongs.get(0).get("totalStreams")).isEqualTo(90L);
        List<Map<String, Object>> uploads = (List<Map<String, Object>>) d.get("recentUploads");
        assertThat(uploads).extracting(u -> u.get("id")).containsExactly("j2", "j1");
        assertThat(uploads.get(0).get("stages")).isInstanceOf(List.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchNeedsTwoCharactersAndMatchesSongsArtistsAndPlaylists() {
        assertThat((List<?>) service().search("a").get("songs")).isEmpty();
        Map<String, Object> r = service().search("arij");
        assertThat((List<Map<String, Object>>) r.get("songs")).extracting(s -> s.get("id")).containsExactly("s1");
        assertThat((List<Map<String, Object>>) r.get("artists")).extracting(a -> a.get("name")).containsExactly("Arijit Singh");
        assertThat((List<?>) service().search("100%_").get("songs")).isEmpty();   // wildcards escape
    }
}
