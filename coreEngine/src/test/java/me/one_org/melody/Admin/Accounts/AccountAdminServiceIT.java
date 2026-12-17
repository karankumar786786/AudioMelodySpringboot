package me.one_org.melody.Admin.Accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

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

import com.recombee.api_client.RecombeeClient;

import java.time.LocalDateTime;
import me.one_org.melody.Services.Authentication.OtpStore;
import me.one_org.melody.Services.Authentication.UserSessionStore;
import me.one_org.melody.Support.TestValkey;
import me.one_org.melody.Admin.Auth.AdminPrincipal;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Counters;

/** Asli Postgres: users list (role / counts), admin banana / hatana, block rules, sessions, delete. */
@Testcontainers(disabledWithoutDocker = true)
class AccountAdminServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;
    AccountAdminService accounts;

    static final AdminPrincipal ADMIN = new AdminPrincipal("ad", "ad@x.com", "Ad", "ADMIN", "ACTIVE", null, false);
    static final AdminPrincipal BOSS = new AdminPrincipal("u-boss", "boss@x.com", "Boss", "SUPER_ADMIN", "ACTIVE", null, false);

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        client = JdbcClient.create(ds);
    }

    UserSessionStore sessions;

    private void session(String id, String deviceId) {
        LocalDateTime now = LocalDateTime.now();
        sessions.save(new UserSessionStore.UserSession(id, "u-fan", deviceId, OtpStore.hash("rt-" + id), null, null, null,
                now, now.plusDays(1), now, now));
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void seed() {
        for (String t : List.of("user_playlists", "admin_users", "users")) jdbc.update("DELETE FROM " + t);
        jdbc.update("UPDATE pagination_metadata SET total_count = 3, active_count = 3, blocked_count = 0 WHERE entity_name = 'UsersEntity'");
        jdbc.update("""
                INSERT INTO users (id, user_name, email, status, created_at) VALUES
                  ('u-boss','Boss','boss@x.com','ACTIVE', now() - interval '3 day'),
                  ('u-ad','Ad','ad@x.com','ACTIVE', now() - interval '2 day'),
                  ('u-fan','Fan','fan@x.com','ACTIVE', now() - interval '1 day')""");
        jdbc.update("INSERT INTO admin_users (id, email, name, role, status) VALUES ('u-boss','boss@x.com','Boss','SUPER_ADMIN','ACTIVE'),('u-ad','ad@x.com','Ad','ADMIN','ACTIVE')");
        TestValkey.flush();
        sessions = new UserSessionStore(TestValkey.kv());
        session("s1", "d1");
        session("s2", "d2");
        jdbc.update("INSERT INTO user_playlists (id, name, user_id) VALUES ('p1','Mine','u-fan')");
        accounts = new AccountAdminService(client, new Counters(client, mock(ObjectProvider.class)), mock(RecombeeClient.class), sessions);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listShowsRolesAndCounts() {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) accounts.list(0, 20, null, null, null).get("content");
        assertThat(rows).extracting(r -> r.get("email")).containsExactly("fan@x.com", "ad@x.com", "boss@x.com");
        assertThat(rows.get(0)).containsEntry("role", "USER").containsEntry("deviceCount", 2).containsEntry("playlistCount", 1);
        assertThat(rows.get(2)).containsEntry("role", "SUPER_ADMIN");
        assertThat((List<?>) accounts.list(0, 20, null, "user", null).get("content")).hasSize(1);
        assertThat((List<?>) accounts.list(0, 20, "AD@", null, null).get("content")).hasSize(1);
    }

    @Test
    void adminRulesAndSessions() {
        assertThatThrownBy(() -> accounts.block("boss@x.com", BOSS)).isInstanceOf(AdminApiException.class);
        assertThatThrownBy(() -> accounts.block("ad@x.com", ADMIN)).isInstanceOf(AdminApiException.class);
        accounts.block("fan@x.com", ADMIN);
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = 'u-fan'", String.class)).isEqualTo("BLOCKED");
        assertThat(sessions.list("u-fan")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT blocked_count FROM pagination_metadata WHERE entity_name = 'UsersEntity'", Long.class)).isEqualTo(1L);
        accounts.unblock("fan@x.com", ADMIN);

        accounts.upgrade("fan@x.com");
        assertThatThrownBy(() -> accounts.upgrade("fan@x.com")).isInstanceOf(AdminApiException.class);
        accounts.demote("fan@x.com");
        assertThatThrownBy(() -> accounts.demote("boss@x.com")).isInstanceOf(AdminApiException.class);

        session("s3", "d3");
        assertThat((List<?>) accounts.sessions("fan@x.com").get("sessions")).hasSize(1);
        assertThatThrownBy(() -> accounts.revokeSession("fan@x.com", "nope")).isInstanceOf(AdminApiException.class);
        assertThat(accounts.revokeAll("fan@x.com").get("message")).isEqualTo("Revoked 1 session(s) for fan@x.com");

        assertThatThrownBy(() -> accounts.delete("boss@x.com", BOSS)).isInstanceOf(AdminApiException.class);
        accounts.delete("ad@x.com", BOSS);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = 'u-ad'", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM admin_users WHERE email = 'ad@x.com'", Long.class)).isZero();
    }
}
