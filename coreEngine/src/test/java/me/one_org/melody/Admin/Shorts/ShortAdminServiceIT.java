package me.one_org.melody.Admin.Shorts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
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
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.Pipeline;
import me.one_org.melody.Admin.Common.S3Files;

/** Asli Postgres: admin short banana, pipeline callbacks, hide / unhide, reports, ban, summary. */
@Testcontainers(disabledWithoutDocker = true)
class ShortAdminServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    final List<String> events = new ArrayList<>();
    ShortAdminService shorts;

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
        for (String t : List.of("short_reports", "shorts", "songs", "users")) jdbc.update("DELETE FROM " + t);
        jdbc.update("INSERT INTO users (id, user_name, email, status) VALUES ('u1','a','a@x.com','ACTIVE'),('u2','b','b@x.com','ACTIVE')");
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id)
                VALUES ('s1','Tune','X',1,'k','i','hi','0','ACTIVE','j1')""");
        events.clear();
        Pipeline pipeline = new Pipeline((name, data, id) -> events.add(name), client,
                new Counters(client, mock(ObjectProvider.class)));
        S3Files s3 = new S3Files("ap-southeast-1", "", "temp", "prod") {
            @Override public String presignTempUpload(String key) { return "https://s3/" + key; }
        };
        shorts = new ShortAdminService(client, s3, pipeline);
    }

    @Test
    void adminShortLifecycle() {
        Map<String, Object> url = shorts.uploadUrl("video/quicktime");
        assertThat((String) url.get("rawKey")).startsWith("shorts-raw/").endsWith(".mov");
        assertThatThrownBy(() -> shorts.uploadUrl("image/png")).isInstanceOf(AdminApiException.class);
        assertThatThrownBy(() -> shorts.create("ad1", Map.of("rawKey", "elsewhere/x.mp4"))).isInstanceOf(AdminApiException.class);

        Map<String, Object> s = shorts.create("ad1", Map.of("rawKey", url.get("rawKey"), "caption", "  hi   there ", "songId", "s1"));
        String id = (String) s.get("id");
        assertThat(s).containsEntry("status", "PROCESSING").containsEntry("caption", "hi there").containsEntry("songTitle", "Tune");
        assertThat(events).containsExactly("shorts/process");

        assertThatThrownBy(() -> shorts.processed(id, Map.of())).isInstanceOf(AdminApiException.class);
        Map<String, Object> ready = shorts.processed(id, Map.of("hlsKey", "shorts/x/master.m3u8", "durationMs", 9000));
        assertThat(ready).containsEntry("status", "READY").containsEntry("durationMs", 9000);
        assertThat((String) ready.get("publishedAt")).endsWith("+00:00");

        assertThat(shorts.hide(id, null)).containsEntry("status", "HIDDEN").containsEntry("hiddenReason", "Hidden by an admin");
        assertThat(shorts.unhide(id)).containsEntry("status", "READY");
        assertThatThrownBy(() -> shorts.unhide(id)).isInstanceOf(AdminApiException.class);

        assertThat(shorts.update(id, Map.of("songId", ""))).containsEntry("songId", null);
        shorts.delete(id);
        assertThat(events).containsExactly("shorts/process", "shorts/delete");
        assertThat(shorts.list(null, null, null, null, null, null, null).get("paginationMetaData"))
                .extracting(m -> ((Map<?, ?>) m).get("totalCount")).isEqualTo(0L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void reportsBansAndSummary() {
        jdbc.update("""
                INSERT INTO shorts (id, owner_type, user_id, status, hls_key, views_count, reports_count)
                VALUES ('sh1','LISTENER','u1','READY','h',40,2)""");
        jdbc.update("INSERT INTO short_reports (short_id, reporter_id, reason) VALUES ('sh1','u2','SPAM')");
        Map<String, Object> reports = shorts.reports(null, null, null);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) reports.get("content");
        assertThat(rows).singleElement().satisfies(r -> assertThat(r).containsEntry("reporterEmail", "b@x.com"));

        assertThat(shorts.summary()).containsEntry("published", 1L).containsEntry("views", 40L).containsEntry("openReports", 1L);
        shorts.resolveReport(String.valueOf(rows.get(0).get("id")), "hide");
        assertThat(jdbc.queryForMap("SELECT status, hidden_reason FROM shorts WHERE id = 'sh1'"))
                .containsEntry("status", "HIDDEN").containsEntry("hidden_reason", "Reported: spam");
        assertThat(shorts.summary()).containsEntry("openReports", 0L);
        assertThatThrownBy(() -> shorts.resolveReport("abc", "hide")).isInstanceOf(AdminApiException.class);

        assertThat(shorts.ban("u1", 0, false).get("bannedUntil")).isNotNull();
        assertThat(shorts.ban("u1", null, true)).containsEntry("bannedUntil", null);
        assertThatThrownBy(() -> shorts.ban("ghost", 3, false)).isInstanceOf(AdminApiException.class);
    }
}
