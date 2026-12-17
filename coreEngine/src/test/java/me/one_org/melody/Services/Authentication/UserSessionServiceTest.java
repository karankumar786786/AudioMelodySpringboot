package me.one_org.melody.Services.Authentication;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.one_org.melody.Dto.Controllers.User.UserSessionDto;
import me.one_org.melody.Services.Authentication.UserSessionStore.UserSession;
import me.one_org.melody.Support.InMemoryStateKv;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test: UserSessionService asli UserSessionStore ke saath, Redis ki jagah memory wala StateKv.
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
class UserSessionServiceTest {

    private UserSessionStore sessions;
    private UserSessionService userSessionService;

    @BeforeEach
    void setUp() {
        sessions = new UserSessionStore(new InMemoryStateKv());
        userSessionService = new UserSessionService(sessions);
    }

    private void save(String id, String deviceId, LocalDateTime updatedAt) {
        sessions.save(new UserSession(id, "user-1", deviceId, OtpStore.hash("rt-" + id), null, null, null,
                null, LocalDateTime.now().plusDays(5), updatedAt.minusDays(1), updatedAt));
    }

    @Test
    @DisplayName("Should retrieve user sessions and mark current device")
    void shouldGetUserSessions() {
        save("sess-1", "device-phone", LocalDateTime.now().minusDays(1));
        save("sess-2", "device-laptop", LocalDateTime.now());

        List<UserSessionDto> result = userSessionService.getUserSessions("user-1", "device-phone");

        assertThat(result).hasSize(2);
        assertThat(result.get(0).deviceId()).isEqualTo("device-laptop");
        assertThat(result.get(0).isCurrent()).isFalse();
        assertThat(result.get(1).deviceId()).isEqualTo("device-phone");
        assertThat(result.get(1).isCurrent()).isTrue();
        // lastActiveAt na ho to updatedAt, naam na ho to "Unknown Device"
        assertThat(result.get(1).lastActiveAt()).isNotNull();
        assertThat(result.get(1).deviceName()).isEqualTo("Unknown Device");
    }

    @Test
    @DisplayName("Should revoke specific session")
    void shouldRevokeSpecificSession() {
        save("sess-1", "device-phone", LocalDateTime.now());
        save("sess-2", "device-laptop", LocalDateTime.now());
        userSessionService.revokeSession("user-1", "sess-1");
        assertThat(sessions.list("user-1")).extracting(UserSession::id).containsExactly("sess-2");
    }

    @Test
    @DisplayName("Should revoke other sessions")
    void shouldRevokeOtherSessions() {
        save("sess-1", "device-phone", LocalDateTime.now());
        save("sess-2", "device-laptop", LocalDateTime.now());
        userSessionService.revokeOtherSessions("user-1", "device-phone");
        assertThat(sessions.list("user-1")).extracting(UserSession::deviceId).containsExactly("device-phone");
    }
}
