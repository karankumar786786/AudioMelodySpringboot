package me.one_org.melody.Admin.Auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import jakarta.servlet.http.Cookie;

/** Unit test: admin filter API key / session token kahan se padhta hai aur kab 401 deta hai. */
class AdminAuthFilterTest {

    private final AdminAuthService auth = mock(AdminAuthService.class);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private AdminPrincipal principal() {
        return SecurityContextHolder.getContext().getAuthentication() == null ? null
                : (AdminPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    @Test
    void serviceKeyLogsInAsAdminServiceButBlankKeysNeverMatch() throws Exception {
        AdminAuthFilter filter = new AdminAuthFilter(auth, List.of("", "secret-key"));

        MockHttpServletRequest good = new MockHttpServletRequest();
        good.addHeader("X-API-KEY", "secret-key");
        filter.doFilter(good, new MockHttpServletResponse(), new MockFilterChain());
        assertThat(principal().service()).isTrue();
        assertThat(principal().role()).isEqualTo("ADMIN");
        SecurityContextHolder.clearContext();

        MockHttpServletRequest wrong = new MockHttpServletRequest();
        wrong.addHeader("X-API-KEY", "nope");
        filter.doFilter(wrong, new MockHttpServletResponse(), new MockFilterChain());
        assertThat(principal()).isNull();
    }

    @Test
    void readsTheSessionFromHeaderAuthorizationOrCookie() throws Exception {
        AdminPrincipal admin = new AdminPrincipal("a1", "a@x.com", "A", "ADMIN", "ACTIVE", "pub", false);
        when(auth.authenticate("tok")).thenReturn(Optional.of(admin));
        AdminAuthFilter filter = new AdminAuthFilter(auth, List.of());

        MockHttpServletRequest header = new MockHttpServletRequest();
        header.addHeader("X-Session-Id", "tok");
        MockHttpServletRequest bearer = new MockHttpServletRequest();
        bearer.addHeader("Authorization", "Session tok");
        MockHttpServletRequest cookie = new MockHttpServletRequest();
        cookie.setCookies(new Cookie(AdminCookies.SESSION_COOKIE, "tok"));

        for (MockHttpServletRequest req : List.of(header, bearer, cookie)) {
            SecurityContextHolder.clearContext();
            filter.doFilter(req, new MockHttpServletResponse(), new MockFilterChain());
            assertThat(principal()).isEqualTo(admin);
        }
    }

    @Test
    void expiredSessionGets401AndNoSessionPassesThrough() throws Exception {
        when(auth.authenticate(anyString())).thenReturn(Optional.empty());
        AdminAuthFilter filter = new AdminAuthFilter(auth, List.of());

        MockHttpServletRequest expired = new MockHttpServletRequest();
        expired.addHeader("X-Session-Id", "old");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(expired, res, chain);
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();   // aage nahi gaya

        MockHttpServletRequest none = new MockHttpServletRequest();
        MockFilterChain passChain = new MockFilterChain();
        filter.doFilter(none, new MockHttpServletResponse(), passChain);
        assertThat(passChain.getRequest()).isNotNull();
        verify(auth, never()).authenticate(null);
    }

    @Test
    void staleCookieIsClearedAndIgnoredOnLoginButStill401Elsewhere() throws Exception {
        when(auth.authenticate(anyString())).thenReturn(Optional.empty());
        AdminAuthFilter filter = new AdminAuthFilter(auth, List.of(), new AdminCookies("", false, "Lax"));

        // Login pe purana cookie: request aage jaati hai, cookies saaf
        MockHttpServletRequest login = new MockHttpServletRequest("POST", "/admin/auth/login");
        login.setCookies(new Cookie(AdminCookies.SESSION_COOKIE, "stale"));
        MockHttpServletResponse loginRes = new MockHttpServletResponse();
        MockFilterChain loginChain = new MockFilterChain();
        filter.doFilter(login, loginRes, loginChain);
        assertThat(loginChain.getRequest()).isNotNull();
        assertThat(loginRes.getStatus()).isEqualTo(200);
        assertThat(principal()).isNull();
        assertThat(loginRes.getHeaders("Set-Cookie"))
                .anyMatch(c -> c.startsWith(AdminCookies.SESSION_COOKIE + "=") && c.contains("Max-Age=0"))
                .anyMatch(c -> c.startsWith(AdminCookies.REFRESH_COOKIE + "=") && c.contains("Max-Age=0"));

        // Baaki admin route: 401, par cookies tab bhi saaf
        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/admin/artist");
        other.setCookies(new Cookie(AdminCookies.SESSION_COOKIE, "stale"));
        MockHttpServletResponse otherRes = new MockHttpServletResponse();
        MockFilterChain otherChain = new MockFilterChain();
        filter.doFilter(other, otherRes, otherChain);
        assertThat(otherRes.getStatus()).isEqualTo(401);
        assertThat(otherChain.getRequest()).isNull();
        assertThat(otherRes.getHeaders("Set-Cookie")).anyMatch(c -> c.contains("Max-Age=0"));
    }
}
