package me.one_org.melody.Admin.Auth;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Admin login / profile / sessions - Django ke /admin/auth/* jaise hi URLs aur JSON.
 * (Bina /admin wale /auth/* aur /api/user/profile coreEngine me app users ke hain, isliye admin website
 * ab sirf /admin/auth/* use karti hai.)
 */
// OTP aur session tokens args me hote hain: logging aspect inhe kabhi log na kare
@me.one_org.melody.Aspects.NoLogging
@RestController
@RequestMapping("/admin/auth")
public class AdminAuthController {

    private final AdminAuthService auth;
    private final AdminCookies cookies;

    public AdminAuthController(AdminAuthService auth, AdminCookies cookies) {
        this.auth = auth;
        this.cookies = cookies;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody(required = false) Map<String, Object> body, HttpServletResponse res) {
        String temp = auth.login(str(body, "email"));
        cookies.clear(res);
        return Map.of("tempToken", temp, "message", "Verification code has been sent to your email.");
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody(required = false) Map<String, Object> body,
                                                        HttpServletResponse res) {
        String name = str(body, "userName");
        if (name.isBlank()) name = str(body, "name");
        String temp = auth.register(name, str(body, "email"));
        cookies.clear(res);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("tempToken", temp, "message", "Registration verification code sent."));
    }

    @PostMapping("/verify-otp")
    public Map<String, Object> verify(@RequestBody(required = false) Map<String, Object> body,
                                      HttpServletRequest req, HttpServletResponse res) {
        AdminAuthService.Tokens tokens = auth.verify(tempToken(req, body), str(body, "otp"), ip(req), req.getHeader("User-Agent"));
        cookies.set(res, tokens);
        return tokenBody(req, tokens);
    }

    @PostMapping("/resend-otp")
    public Map<String, Object> resend(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest req) {
        String temp = auth.resend(tempToken(req, body));
        return Map.of("tempToken", temp, "message", "New OTP sent successfully.");
    }

    @PostMapping("/refresh-token")
    public Map<String, Object> refresh(@RequestBody(required = false) Map<String, Object> body,
                                       HttpServletRequest req, HttpServletResponse res) {
        String refresh = AdminCookies.read(req, AdminCookies.REFRESH_COOKIE);
        if (refresh == null) refresh = str(body, "refreshSessionId");
        AdminAuthService.Tokens tokens = auth.refresh(refresh, ip(req), req.getHeader("User-Agent"));
        cookies.set(res, tokens);
        return tokenBody(req, tokens);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestBody(required = false) Map<String, Object> body,
                                      HttpServletRequest req, HttpServletResponse res) {
        String refresh = AdminCookies.read(req, AdminCookies.REFRESH_COOKIE);
        if (refresh == null) refresh = str(body, "refreshSessionId");
        auth.logout(AdminAuthFilter.sessionToken(req), refresh);
        cookies.clear(res);
        return Map.of("message", "Logged out successfully");
    }

    @GetMapping({"/profile", "/me"})
    public Map<String, Object> profile(@AuthenticationPrincipal AdminPrincipal me, HttpServletRequest req) {
        Map<String, Object> body = auth.profile(me);
        if (AdminCookies.isWebClient(req)) body.remove("sessionId");
        return body;
    }

    @PatchMapping("/profile")
    public Map<String, Object> updateProfile(@AuthenticationPrincipal AdminPrincipal me,
                                             @RequestBody(required = false) Map<String, Object> body) {
        String name = str(body, "name");
        if (name.isBlank()) name = str(body, "userName");
        return auth.updateName(me, name);
    }

    @GetMapping("/sessions")
    public Map<String, Object> sessions(@AuthenticationPrincipal AdminPrincipal me) {
        return Map.of("sessions", auth.listSessions(me));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Map<String, Object> revoke(@AuthenticationPrincipal AdminPrincipal me, @PathVariable String sessionId) {
        auth.revoke(me, sessionId);
        return Map.of("message", "Session " + sessionId + " revoked successfully");
    }

    @PostMapping("/sessions/revoke-all")
    public Map<String, Object> revokeAll(@AuthenticationPrincipal AdminPrincipal me) {
        int n = auth.revokeAllExceptCurrent(me);
        return Map.of("message", "Revoked " + n + " session(s). Current session preserved.");
    }

    /** Django jaisa error body: { message, ...extra }; zaroorat ho to cookies saaf. */
    @ExceptionHandler(AdminAuthException.class)
    public ResponseEntity<Map<String, Object>> onError(AdminAuthException e, HttpServletResponse res) {
        if (e.clearCookies()) cookies.clear(res);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(e.status() == HttpStatus.FORBIDDEN && e.getMessage().startsWith("Cannot revoke") ? "error" : "message",
                e.getMessage());
        body.putAll(e.extra());
        return ResponseEntity.status(e.status()).body(body);
    }

    // ---------------------------------------------------------------- helpers

    /** Website ko tokens body me nahi (cookies me hain); scripts ko dono. */
    private static Map<String, Object> tokenBody(HttpServletRequest req, AdminAuthService.Tokens tokens) {
        if (AdminCookies.isWebClient(req)) return Map.of();
        return Map.of("sessionId", tokens.sessionId(), "refreshSessionId", tokens.refreshSessionId());
    }

    private static String tempToken(HttpServletRequest req, Map<String, Object> body) {
        String t = req.getHeader("X-TEMP-TOKEN");
        if (t == null || t.isBlank()) t = str(body, "token");
        if (t == null || t.isBlank()) t = str(body, "tempToken");
        return t == null ? "" : t.trim();
    }

    private static String ip(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null) return "";
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
}
