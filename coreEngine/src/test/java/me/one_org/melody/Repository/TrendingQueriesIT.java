package me.one_org.melody.Repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Asli Postgres: SongsRepository ki trending native queries (song_listen_daily pe). H2 wale tests me ye table
 * nahi hoti (koi entity nahi), isliye @Query ka SQL reflection se nikal ke yahan seedha chalate hain.
 */
@Testcontainers(disabledWithoutDocker = true)
class TrendingQueriesIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
    static NamedParameterJdbcTemplate named;

    @BeforeAll
    static void seed() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        named = new NamedParameterJdbcTemplate(ds);
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id, genre, full_video_key)
                VALUES ('old-hit','A','x',30,'k','i','hi','0','ACTIVE','j1','Pop', NULL),
                       ('new-hit','B','y',30,'k','i','hi','0','ACTIVE','j2','Pop, Rock', 'v/b.mp4'),
                       ('blocked','C','z',30,'k','i','hi','0','BLOCKED','j3','Pop', 'v/c.mp4')""");
        jdbc.update("""
                INSERT INTO song_listen_daily (song_id, day, plays, qualified_streams, completions, skips, listened_ms) VALUES
                  ('old-hit', ?, 100, 90, 80, 0, 0),
                  ('new-hit', ?, 10, 8, 5, 0, 0),
                  ('blocked', ?, 500, 500, 500, 0, 0)""", TODAY.minusDays(30), TODAY, TODAY);
    }

    @SuppressWarnings("unchecked")
    static List<String> run(String method, Map<String, Object> params) throws Exception {
        Class<?>[] types = params.containsKey("since")
                ? (params.containsKey("genre") ? new Class<?>[] {LocalDateTime.class, String.class, Pageable.class}
                        : new Class<?>[] {LocalDateTime.class, Pageable.class})
                : (params.containsKey("genre") ? new Class<?>[] {String.class, Pageable.class} : new Class<?>[] {Pageable.class});
        Query q = SongsRepository.class.getMethod(method, types).getAnnotation(Query.class);
        assertThat(q.nativeQuery()).isTrue();
        return named.queryForList(q.value() + " LIMIT 10", params, String.class);
    }

    @Test
    void windowKeepsOnlyRecentDaysAndSkipsInactiveSongs() throws Exception {
        LocalDateTime weekAgo = TODAY.minusDays(7).atStartOfDay();
        assertThat(run("findTrendingSongIdsSince", Map.of("since", weekAgo))).containsExactly("new-hit");
        assertThat(run("findTrendingSongIdsAllTime", Map.of())).containsExactly("old-hit", "new-hit");
    }

    @Test
    void genreAndVideoVariants() throws Exception {
        LocalDateTime weekAgo = TODAY.minusDays(7).atStartOfDay();
        // Exact genre match: "Pop, Rock" != "pop"
        assertThat(run("findTrendingSongIdsAllTimeAndGenre", Map.of("genre", "pop"))).containsExactly("old-hit");
        assertThat(run("findTrendingSongIdsSinceAndGenre", Map.of("since", weekAgo, "genre", "pop"))).isEmpty();
        // Videos: sirf full_video_key wale; genre LIKE se "Pop, Rock" bhi milta hai
        assertThat(run("findTrendingVideoIdsAllTime", Map.of())).containsExactly("new-hit");
        assertThat(run("findTrendingVideoIdsSince", Map.of("since", weekAgo))).containsExactly("new-hit");
        assertThat(run("findTrendingVideoIdsAllTimeAndGenre", Map.of("genre", "rock"))).containsExactly("new-hit");
        assertThat(run("findTrendingVideoIdsSinceAndGenre", Map.of("since", weekAgo, "genre", "rock"))).containsExactly("new-hit");
    }
}
