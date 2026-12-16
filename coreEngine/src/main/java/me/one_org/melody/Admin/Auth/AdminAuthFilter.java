package me.one_org.melody.Admin.Auth;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * /admin/** aur /webhook/** ki har request pe admin pehchaanta hai (Django ka AdminSessionAuthentication):
 * <ol>
 *   <li>Andar ki service ka API key (X-API-KEY / X-APPLICATION-API-KEY / api-key) -> ADMIN service.</li>
 *   <li>Session token: X-Session-Id / X-Admin-Session / Session-Id header, ya "Authorization: Session|Bearer|Token x",
 *       ya admin_session cookie -> Postgres session -> admin.</li>
 * </ol>
 * Kuch na mile to request bina login ke aage jaati hai (security rules 401 denge). Galat / expire session pe 401.
 * <p>
 * Purana (stale) token: admin cookies response me hi saaf kar dete hain (HttpOnly hain, website khud nahi hata sakti).
 * Login / register / OTP / refresh / logout pe purana token ignore - warna banda kabhi dobara login hi nahi kar paata.
 */
public class AdminAuthFilter extends OncePerRequestFilter {

    /** Bina login wale auth routes (AdminSecurityConfig me permitAll). */
    static final List<String> PUBLIC_AUTH_PATHS = List.of("/admin/auth/login", "/admin/auth/register",
            "/admin/auth/verify-otp", "/admin/auth/resend-otp", "/admin/auth/refresh-token", "/admin/auth/logout");

    private final AdminAuthService auth;
    private final List<String> serviceKeys;
    private final AdminCookies cookies;

    public AdminAuthFilter(AdminAuthService auth, List<String> serviceKeys) {
        this(auth, serviceKeys, null);
    }

    public AdminAuthFilter(AdminAuthService auth, List<String> serviceKeys, AdminCookies cookies) {
        this.auth = auth;
        this.cookies = cookies;
        this.serviceKeys = new ArrayList<>();
        for (String k : serviceKeys) if (k != null && !k.isBlank()) this.serviceKeys.add(k.trim());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String apiKey = first(request.getHeader("X-API-KEY"), request.getHeader("X-APPLICATION-API-KEY"),
                request.getHeader("api-key"));
        if (apiKey != null && serviceKeys.stream().anyMatch(k -> AdminTokens.constantTimeEquals(k, apiKey))) {
            login(AdminPrincipal.serviceAccount(), apiKey);
            chain.doFilter(request, response);
            return;
        }

        String token = sessionToken(request);
        if (token != null) {
            String problem;
            try {
                var principal = auth.authenticate(token);
                problem = principal.isEmpty() ? "Admin session has expired or is invalid. Please log in again." : null;
                principal.ifPresent(p -> login(p, token));
            } catch (AdminAuthException e) {
                problem = e.getMessage();
            }
            if (problem != null) {
                // Purana token: cookies saaf. Auth routes pe bina login aage jaane do, baaki pe 401.
                if (cookies != null) cookies.clear(response);
                if (!isPublicAuthPath(request)) {
                    reject(response, problem);
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }

    static boolean isPublicAuthPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String ctx = request.getContextPath();
        if (path == null) return false;
        if (ctx != null && !ctx.isEmpty() && path.startsWith(ctx)) path = path.substring(ctx.length());
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        return PUBLIC_AUTH_PATHS.contains(path);
    }

    /** Session token kahan se bhi aaye (header pehle, cookie baad me). */
    static String sessionToken(HttpServletRequest request) {
        String token = first(request.getHeader("X-Session-Id"), request.getHeader("X-Admin-Session"),
                request.getHeader("Session-Id"));
        if (token == null) {
            String header = request.getHeader("Authorization");
            if (header != null) {
                String[] parts = header.trim().split("\\s+");
                if (parts.length == 2 && List.of("session", "bearer", "token").contains(parts[0].toLowerCase())) {
                    token = parts[1];
                }
            }
        }
        if (token == null) token = AdminCookies.read(request, AdminCookies.SESSION_COOKIE);
        return token;
    }

    private static void login(AdminPrincipal principal, String credentials) {
        var authentication = new UsernamePasswordAuthenticationToken(principal, credentials, principal.authorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static void reject(HttpServletResponse response, String message) throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setHeader("WWW-Authenticate", "Session realm=\"admin\"");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"message\":\"" + message.replace("\"", "'") + "\"}");
    }

    private static String first(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.trim();
        return null;
    }
}
