package me.one_org.melody.Admin.Auth;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Admin website ki HttpOnly cookies: admin_session (7 din) aur refresh_session (30 din) - Django jaise naam.
 * Secure / SameSite / domain wahi auth.cookie.* settings jo app ki cookies use karti hain.
 * Website "X-Admin-Client: web" bhejti hai: tab tokens JSON body me nahi bhejte (sirf cookies me).
 */
@Component
public class AdminCookies {

    public static final String SESSION_COOKIE = "admin_session";
    public static final String REFRESH_COOKIE = "refresh_session";
    public static final String CLIENT_HEADER = "X-Admin-Client";

    private final String domain;
    private final boolean secure;
    private final String sameSite;

    public AdminCookies(@Value("${auth.cookie.domain:}") String domain,
                        @Value("${auth.cookie.secure:true}") boolean secure,
                        @Value("${auth.cookie.same-site:Lax}") String sameSite) {
        this.domain = domain == null ? "" : domain.trim();
        this.secure = secure;
        this.sameSite = sameSite == null || sameSite.isBlank() ? "Lax" : sameSite.trim();
    }

    /** Website (cookie wala client) hai? */
    public static boolean isWebClient(HttpServletRequest request) {
        return "web".equalsIgnoreCase(String.valueOf(request.getHeader(CLIENT_HEADER)).trim());
    }

    public void set(HttpServletResponse response, AdminAuthService.Tokens tokens) {
        add(response, SESSION_COOKIE, tokens.sessionId(), AdminAuthService.ACCESS_TTL);
        add(response, REFRESH_COOKIE, tokens.refreshSessionId(), AdminAuthService.REFRESH_TTL);
    }

    public void clear(HttpServletResponse response) {
        add(response, SESSION_COOKIE, "", Duration.ZERO);
        add(response, REFRESH_COOKIE, "", Duration.ZERO);
    }

    /** Request ki cookie ki value (na ho to null). */
    public static String read(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (name.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) return c.getValue();
        }
        return null;
    }

    private void add(HttpServletResponse response, String name, String value, Duration maxAge) {
        ResponseCookie.ResponseCookieBuilder b = ResponseCookie.from(name, value)
                .httpOnly(true).secure(secure).sameSite(sameSite).path("/").maxAge(maxAge);
        if (!domain.isEmpty()) b.domain(domain);
        response.addHeader(HttpHeaders.SET_COOKIE, b.build().toString());
    }
}
