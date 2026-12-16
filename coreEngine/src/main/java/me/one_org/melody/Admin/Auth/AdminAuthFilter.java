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
 */
public class AdminAuthFilter extends OncePerRequestFilter {

    private final AdminAuthService auth;
    private final List<String> serviceKeys;

    public AdminAuthFilter(AdminAuthService auth, List<String> serviceKeys) {
        this.auth = auth;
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
            try {
                var principal = auth.authenticate(token);
                if (principal.isEmpty()) {
                    reject(response, "Admin session has expired or is invalid. Please log in again.");
                    return;
                }
                login(principal.get(), token);
            } catch (AdminAuthException e) {
                reject(response, e.getMessage());
                return;
            }
        }
        chain.doFilter(request, response);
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
