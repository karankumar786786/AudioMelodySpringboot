package me.one_org.melody.Admin.Analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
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

/**
 * Asli Postgres: song analytics (events wali tables + history fallback) aur overview; timeline hooks ka hisaab.
 * "Aaj" fixed hai (TODAY, UTC) aur seed me din / time seedhe Java se jaate hain - Postgres ka current_date / now()
 * JDBC session ke timezone (machine ka, jaise IST) pe chalta hai, jisse raat 00:00-05:30 IST me test fail hota tha.
 */
@Testcontainers(disabledWithoutDocker = true)
class AnalyticsServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);

    static JdbcTemplate jdbc;
    static AnalyticsService analytics;

    @BeforeAll
    static void seed() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        analytics = new AnalyticsService(JdbcClient.create(ds), CLOCK);
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id)
                VALUES ('s1','One','A',30,'k','i','hi','0','ACTIVE','j1'), ('s2','Two','B',30,'k','i','hi','0','ACTIVE','j2')""");
        jdbc.update("INSERT INTO users (id, user_name, email) VALUES ('u1','a','a@x.com'),('u2','b','b@x.com')");
        jdbc.update("""
                INSERT INTO song_listen_daily (song_id, day, plays, qualified_streams, completions, skips, listened_ms)
                VALUES ('s1', ?, 30, 25, 20, 5, 7200000), ('s1', ?, 10, 8, 5, 1, 0)""", TODAY, TODAY.minusDays(10));
        jdbc.update("""
                INSERT INTO song_quality_daily (song_id, day, quality, platform, plays, listened_ms, startup_ms_sum, startup_samples,
                                                rebuffer_count, rebuffer_ms)
                VALUES ('s1', ?, 'HIGH', 'ios', 30, 900000, 6000, 30, 3, 100000)""", TODAY);
        // s2: sirf history (events nahi) -> fallback
        jdbc.update("""
                INSERT INTO user_history (id, user_id, song_id, part, listened_at)
                VALUES ('h1','u1','s2',95, ?), ('h2','u2','s2',40, ?)""", TODAY.atTime(10, 0), TODAY.atTime(11, 0));
        jdbc.update("INSERT INTO song_timeline (song_id, sec, listens, exits, skips, seeks_away, seeks_into) VALUES ('s1',0,10,1,0,0,0),('s1',5,6,2,1,1,0)");
    }

    @Test
    @SuppressWarnings("unchecked")
    void songUsesEventsAndComparesPeriods() {
        Map<String, Object> out = analytics.song("s1", "7d");
        Map<String, Object> kpis = (Map<String, Object>) out.get("kpis");
        Map<String, Object> cur = (Map<String, Object>) kpis.get("current");
        assertThat(cur).containsEntry("source", "events").containsEntry("plays", 30L).containsEntry("skipRate", 0.1667)
                .containsEntry("completionRate", 0.6667).containsEntry("listenedHours", 2.0);
        assertThat((Map<String, Object>) kpis.get("previous")).containsEntry("plays", 10L);
        assertThat((Map<String, Object>) kpis.get("change")).containsEntry("plays", 2.0);
        assertThat((List<?>) out.get("daily")).hasSize(1);
        assertThat(((List<Map<String, Object>>) out.get("quality")).get(0)).containsEntry("avgStartupMs", 200L)
                .containsEntry("rebuffersPerPlay", 0.1);
        Map<String, Object> timeline = (Map<String, Object>) out.get("timeline");
        assertThat((List<?>) timeline.get("seconds")).hasSize(30);
        assertThat((Map<String, Object>) out.get("lake")).containsEntry("available", false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void songFallsBackToHistoryAndOverviewRanks() {
        Map<String, Object> cur = (Map<String, Object>) ((Map<String, Object>) analytics.song("s2", "30d").get("kpis")).get("current");
        assertThat(cur).containsEntry("source", "history").containsEntry("plays", 2L).containsEntry("listeners", 2L)
                .containsEntry("completions", 1L).containsEntry("skipRate", null).containsEntry("avgListened", 0.675);

        Map<String, Object> ov = analytics.overview("all");
        List<Map<String, Object>> top = (List<Map<String, Object>>) ov.get("topSongs");
        assertThat(top).singleElement().satisfies(t -> assertThat(t).containsEntry("songId", "s1").containsEntry("plays", 40L)
                .containsEntry("title", "One"));
        assertThat((List<Map<String, Object>>) ov.get("topCompletion")).hasSize(1);
        assertThat(((List<Map<String, Object>>) ov.get("qualityMix")).get(0)).containsEntry("quality", "HIGH");
        assertThat(((Map<String, Object>) ov.get("range")).get("start")).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void timelineFindsReplayHooks() {
        // 0-9 sab sunte hain (100), 10-19 kam (40), 20-29 log wapas aate hain (90) -> hook 20-30
        List<long[]> rows = new ArrayList<>();
        for (int s = 0; s < 30; s++) rows.add(new long[] {s, s < 10 ? 100 : s < 20 ? 40 : 90, s == 9 ? 60 : 0, 0, 0, 0});
        Map<String, Object> t = AnalyticsService.buildTimeline(rows, 30);
        List<Map<String, Object>> hooks = (List<Map<String, Object>>) t.get("hooks");
        assertThat(hooks).first().satisfies(h -> assertThat(h).containsEntry("startSec", 20).containsEntry("score", 500L));
        assertThat((Map<String, Object>) t.get("summary")).containsEntry("trackedPlays", 100L).containsEntry("earlyExitRate", 1.0);
        assertThat(AnalyticsService.Range.parse("bogus", LocalDate.of(2026, 1, 31)).start()).isEqualTo(LocalDate.of(2026, 1, 2));
    }
}
