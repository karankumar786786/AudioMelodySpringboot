package me.one_org.melody.Admin.Auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Support.TestValkey;
import me.one_org.melody.Dto.Queue.MailQueueDto;
import me.one_org.melody.Queue.MailQueue;

/**
 * Asli Postgres (admin_users) + asli Valkey (sessions / OTP): admin login ka poora flow - pehla admin SUPER_ADMIN, OTP attempts,
 * session, refresh rotation, logout, revoke rules, blocked admin. MailQueue mock se bheja gaya OTP padhte hain.
 */
@Testcontainers(disabledWithoutDocker = true)
class AdminAuthServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    MailQueue mail;
    AdminAuthService auth;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds)
                .locations("filesystem:../migration/src/main/resources/db/migration")
                .load().migrate();
        jdbc = new JdbcTemplate(ds);
        client = JdbcClient.create(ds);
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM admin_users");
        TestValkey.flush();
        mail = mock(MailQueue.class);
        auth = new AdminAuthService(client, mail, TestValkey.kv());
    }

    /** Is email pe bheja gaya sabse naya OTP. */
    private String lastOtp() {
        ArgumentCaptor<MailQueueDto> c = ArgumentCaptor.forClass(MailQueueDto.class);
        verify(mail, atLeastOnce()).queueMail(c.capture());
        List<MailQueueDto> all = c.getAllValues();
        return all.get(all.size() - 1).otp();
    }

    private AdminAuthService.Tokens registerAndVerify(String name, String email) {
        String temp = auth.register(name, email);
        return auth.verify(temp, lastOtp(), "1.2.3.4", "junit");
    }

    @Test
    void firstAdminBecomesSuperAdminAndLaterOnesAreAdmins() {
        assertThatThrownBy(() -> auth.login("nobody@x.com"))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.extra()).containsEntry("initialSetupRequired", true);
                });

        var first = registerAndVerify("Karan", "Boss@X.com");
        AdminPrincipal boss = auth.authenticate(first.sessionId()).orElseThrow();
        assertThat(boss.role()).isEqualTo("SUPER_ADMIN");
        assertThat(boss.email()).isEqualTo("boss@x.com");

        var second = registerAndVerify("Second", "two@x.com");
        assertThat(auth.authenticate(second.sessionId()).orElseThrow().role()).isEqualTo("ADMIN");

        assertThatThrownBy(() -> auth.register("Dup", "two@x.com"))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        // Token Redis me plain nahi hai (na key me, na value me), aur har key pe TTL hai
        var redis = TestValkey.template();
        var keys = redis.keys("state:admin:*");
        assertThat(keys).isNotEmpty().noneMatch(k -> k.contains(first.sessionId()) || k.contains(first.refreshSessionId()));
        for (String k : keys) {
            assertThat(redis.getExpire(k)).as(k).isPositive();
            if ("string".equals(redis.type(k).code())) {
                assertThat(redis.opsForValue().get(k)).doesNotContain(first.sessionId());
            }
        }
    }

    @Test
    void wrongOtpCountsDownThenInvalidates() {
        registerAndVerify("Boss", "boss@x.com");
        String temp = auth.login("boss@x.com");
        for (int left = 4; left >= 1; left--) {
            int expected = left;
            assertThatThrownBy(() -> auth.verify(temp, "000000x", "ip", "ua"))
                    .isInstanceOfSatisfying(AdminAuthException.class, e -> {
                        assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(e.getMessage()).contains(expected + " attempt(s) remaining");
                    });
        }
        assertThatThrownBy(() -> auth.verify(temp, "000000x", "ip", "ua"))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        // OTP gaya: sahi OTP bhi ab nahi chalega
        String otp = lastOtp();
        assertThatThrownBy(() -> auth.verify(temp, otp, "ip", "ua")).isInstanceOf(AdminAuthException.class);
    }

    @Test
    void resendGivesANewWorkingOtp() {
        registerAndVerify("Boss", "boss@x.com");
        String temp = auth.login("boss@x.com");
        String old = lastOtp();
        auth.resend(temp);
        String fresh = lastOtp();
        assertThatThrownBy(() -> auth.verify(temp, old.equals(fresh) ? "999999x" : old, "ip", "ua"))
                .isInstanceOf(AdminAuthException.class);
        assertThat(auth.verify(temp, fresh, "ip", "ua").sessionId()).startsWith("sess_");
    }

    @Test
    void refreshRotatesAndLogoutEndsTheSession() {
        var tokens = registerAndVerify("Boss", "boss@x.com");
        var next = auth.refresh(tokens.refreshSessionId(), "ip", "ua");
        assertThat(auth.authenticate(tokens.sessionId())).isEmpty();          // purana access band
        assertThatThrownBy(() -> auth.refresh(tokens.refreshSessionId(), "ip", "ua"))  // purana refresh band
                .isInstanceOfSatisfying(AdminAuthException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.clearCookies()).isTrue();
                });
        assertThat(auth.authenticate(next.sessionId())).isPresent();

        auth.logout(next.sessionId(), next.refreshSessionId());
        assertThat(auth.authenticate(next.sessionId())).isEmpty();
        assertThatThrownBy(() -> auth.refresh(next.refreshSessionId(), "ip", "ua")).isInstanceOf(AdminAuthException.class);
    }

    @Test
    void onlySuperAdminsRevokeOtherAdminsSessionsAndRevokeAllKeepsCurrent() {
        var boss = registerAndVerify("Boss", "boss@x.com");
        var admin = registerAndVerify("Admin", "admin@x.com");
        var adminPhone = auth.verify(auth.login("admin@x.com"), lastOtp(), "ip", "phone");
        AdminPrincipal bossMe = auth.authenticate(boss.sessionId()).orElseThrow();
        AdminPrincipal adminMe = auth.authenticate(admin.sessionId()).orElseThrow();

        assertThat(auth.listSessions(adminMe)).hasSize(2)
                .anySatisfy(s -> assertThat(s.get("isCurrent")).isEqualTo(true));
        assertThatThrownBy(() -> auth.revoke(adminMe, bossMe.sessionPublicId()))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThat(auth.revokeAllExceptCurrent(adminMe)).isEqualTo(1);
        assertThat(auth.authenticate(adminPhone.sessionId())).isEmpty();
        assertThat(auth.authenticate(admin.sessionId())).isPresent();

        auth.revoke(bossMe, adminMe.sessionPublicId());   // SUPER_ADMIN kar sakta hai
        assertThat(auth.authenticate(admin.sessionId())).isEmpty();
    }

    @Test
    void blockedAdminsCannotUseOrRefreshSessions() {
        registerAndVerify("Boss", "boss@x.com");
        var admin = registerAndVerify("Admin", "admin@x.com");
        jdbc.update("UPDATE admin_users SET status = 'BLOCKED' WHERE email = 'admin@x.com'");

        assertThatThrownBy(() -> auth.authenticate(admin.sessionId()))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> auth.refresh(admin.refreshSessionId(), "ip", "ua"))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> auth.login("admin@x.com"))
                .isInstanceOfSatisfying(AdminAuthException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void profileAndNameUpdate() {
        var tokens = registerAndVerify("Boss", "boss@x.com");
        AdminPrincipal me = auth.authenticate(tokens.sessionId()).orElseThrow();
        assertThat(auth.profile(me)).containsEntry("name", "Boss").containsKey("lastLogin");
        assertThat(auth.updateName(me, "  New Name ")).containsEntry("name", "New Name");
        assertThat(auth.authenticate(tokens.sessionId()).orElseThrow().name()).isEqualTo("New Name");
    }
}
