package me.one_org.melody.Admin.Auth;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Queue.MailQueueDto;
import me.one_org.melody.Queue.MailQueue;

/**
 * Admin login (pehle Django adminBackend me tha): email -> OTP -> session.
 *
 * <p>Sessions aur OTP Postgres me (V21), Redis me nahi. Asli token kabhi save nahi hote, sirf SHA-256 hash.
 * Access session 7 din ka (har request pe aage badhta hai), refresh 30 din ka; refresh pe dono naye (rotation).
 * OTP email outbox -> Kafka -> coreEngine ka mail consumer se jaata hai.
 */
// OTP aur session tokens args me hote hain: logging aspect inhe kabhi log na kare
@me.one_org.melody.Aspects.NoLogging
@Service
@Slf4j
public class AdminAuthService {

    static final Duration ACCESS_TTL = Duration.ofDays(7);
    static final Duration REFRESH_TTL = Duration.ofDays(30);
    static final Duration OTP_TTL = Duration.ofMinutes(10);
    static final int MAX_OTP_ATTEMPTS = 5;
    /** Session ki expiry har request pe nahi, itne gap ke baad aage badhao (DB writes kam). */
    static final Duration TOUCH_INTERVAL = Duration.ofMinutes(5);

    private final JdbcClient jdbc;
    private final MailQueue mailQueue;

    public AdminAuthService(JdbcClient jdbc, MailQueue mailQueue) {
        this.jdbc = jdbc;
        this.mailQueue = mailQueue;
    }

    /** Login / refresh ke baad milne wale tokens (cookies me jaate hain; scripts ke liye body me bhi). */
    public record Tokens(String sessionId, String refreshSessionId) {}

    record AdminRow(String id, String email, String name, String role, String status) {}

    record OtpRow(String email, String otpHash, String purpose, String userName, String role, int failedAttempts,
                  Instant expiresAt) {}

    // ---------------------------------------------------------------- login / register / OTP

    /** Admin hai to OTP bhejo aur temp token lautao. */
    @Transactional
    public String login(String rawEmail) {
        String email = normalize(rawEmail);
        if (email.isEmpty()) throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Email is required");
        AdminRow admin = findByEmail(email).orElse(null);
        if (admin == null) {
            if (adminCount() == 0) {
                throw new AdminAuthException(HttpStatus.NOT_FOUND,
                        "No administrator accounts registered yet. Please navigate to the Register tab to create the initial Super Administrator.",
                        Map.of("initialSetupRequired", true), false);
            }
            throw new AdminAuthException(HttpStatus.NOT_FOUND,
                    "No admin account found with email '" + email + "'. Please contact your super administrator.");
        }
        if ("BLOCKED".equals(admin.status())) {
            throw new AdminAuthException(HttpStatus.FORBIDDEN, "Your admin account has been suspended or blocked.");
        }
        return startOtp(admin.email(), "LOGIN", null, null);
    }

    /** Naye admin ka OTP shuru; account OTP verify hone par banta hai. Sabse pehla admin SUPER_ADMIN. */
    @Transactional
    public String register(String rawName, String rawEmail) {
        String email = normalize(rawEmail);
        String name = rawName == null ? "" : rawName.trim();
        if (email.isEmpty()) throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Email is required");
        if (name.isEmpty()) throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Name is required");
        if (findByEmail(email).isPresent()) {
            throw new AdminAuthException(HttpStatus.CONFLICT,
                    "An admin account with email '" + email + "' already exists. Please log in.");
        }
        String role = adminCount() == 0 ? "SUPER_ADMIN" : "ADMIN";
        return startOtp(email, "REGISTER", name, role);
    }

    /** Usi temp token ke liye naya OTP (attempts reset, 10 min phir se). */
    @Transactional
    public String resend(String tempToken) {
        if (blank(tempToken)) throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Missing temporary verification token.");
        OtpRow row = otpByTempToken(tempToken)
                .orElseThrow(() -> new AdminAuthException(HttpStatus.BAD_REQUEST, "Verification session has expired."));
        String otp = AdminTokens.otp();
        jdbc.sql("""
                UPDATE admin_otps SET otp_hash = :otp, failed_attempts = 0, expires_at = :exp
                 WHERE email = :email
                """)
                .param("otp", AdminTokens.sha256(otp))
                .param("exp", Timestamp.from(Instant.now().plus(OTP_TTL)))
                .param("email", row.email())
                .update();
        sendOtp(row.email(), row.purpose(), otp);
        return tempToken;
    }

    /** OTP check: sahi ho to (register pe account banao) session do. */
    @Transactional(noRollbackFor = AdminAuthException.class)
    public Tokens verify(String tempToken, String otp, String ip, String userAgent) {
        if (blank(tempToken)) {
            throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Temporary verification token is required in X-TEMP-TOKEN header.");
        }
        if (blank(otp)) throw new AdminAuthException(HttpStatus.BAD_REQUEST, "OTP code is required.");
        OtpRow row = otpByTempToken(tempToken).orElseThrow(() -> new AdminAuthException(HttpStatus.BAD_REQUEST,
                "Verification session has expired or is invalid. Please log in again."));

        String tooMany = "Maximum verification attempts exceeded. For security, this OTP has been invalidated. Please request a new OTP.";
        if (row.failedAttempts() >= MAX_OTP_ATTEMPTS) {
            deleteOtp(row.email());
            throw new AdminAuthException(HttpStatus.TOO_MANY_REQUESTS, tooMany);
        }
        if (!AdminTokens.constantTimeEquals(row.otpHash(), AdminTokens.sha256(otp.trim()))) {
            int failed = row.failedAttempts() + 1;
            int remaining = MAX_OTP_ATTEMPTS - failed;
            if (remaining <= 0) {
                deleteOtp(row.email());
                throw new AdminAuthException(HttpStatus.TOO_MANY_REQUESTS, tooMany);
            }
            jdbc.sql("UPDATE admin_otps SET failed_attempts = :n WHERE email = :email")
                    .param("n", failed).param("email", row.email()).update();
            throw new AdminAuthException(HttpStatus.BAD_REQUEST,
                    "Invalid verification code. " + remaining + " attempt(s) remaining.");
        }

        AdminRow admin;
        if ("REGISTER".equals(row.purpose())) {
            admin = findByEmail(row.email()).orElseGet(() -> {
                String id = UUID.randomUUID().toString();
                String name = blank(row.userName()) ? row.email().split("@")[0] : row.userName();
                String role = blank(row.role()) ? "ADMIN" : row.role();
                jdbc.sql("""
                        INSERT INTO admin_users (id, email, name, role, status) VALUES (:id, :email, :name, :role, 'ACTIVE')
                        ON CONFLICT (email) DO NOTHING
                        """).param("id", id).param("email", row.email()).param("name", name).param("role", role).update();
                return findByEmail(row.email()).orElseThrow();
            });
        } else {
            admin = findByEmail(row.email())
                    .orElseThrow(() -> new AdminAuthException(HttpStatus.NOT_FOUND, "Admin account not found."));
            if ("BLOCKED".equals(admin.status())) {
                throw new AdminAuthException(HttpStatus.FORBIDDEN, "Your admin account is suspended or blocked.");
            }
        }
        deleteOtp(row.email());
        return issue(admin, ip, userAgent);
    }

    // ---------------------------------------------------------------- sessions

    /** Refresh token valid ho to purane band karke naya joda (rotation). */
    @Transactional(noRollbackFor = AdminAuthException.class)
    public Tokens refresh(String refreshToken, String ip, String userAgent) {
        if (blank(refreshToken)) {
            throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Refresh session ID is required.", Map.of(), true);
        }
        String hash = AdminTokens.sha256(refreshToken.trim());
        var row = jdbc.sql("""
                SELECT session_public_id, admin_id FROM admin_refresh_sessions
                 WHERE token_hash = :h AND expires_at > now()
                """).param("h", hash)
                .query((rs, i) -> new String[] {rs.getString(1), rs.getString(2)}).optional()
                .orElseThrow(() -> new AdminAuthException(HttpStatus.UNAUTHORIZED,
                        "Refresh session has expired or is invalid. Please log in again.", Map.of(), true));
        jdbc.sql("DELETE FROM admin_refresh_sessions WHERE token_hash = :h").param("h", hash).update();
        if (row[0] != null) {
            jdbc.sql("DELETE FROM admin_sessions WHERE public_id = :p").param("p", row[0]).update();
        }
        AdminRow admin = findById(row[1]).orElse(null);
        if (admin == null || "BLOCKED".equals(admin.status())) {
            throw new AdminAuthException(HttpStatus.FORBIDDEN, "Admin session revoked or account suspended.", Map.of(), true);
        }
        return issue(admin, ip, userAgent);
    }

    /** Session aur refresh dono band (jo mile). */
    @Transactional
    public void logout(String sessionToken, String refreshToken) {
        if (!blank(sessionToken)) {
            String publicId = jdbc.sql("SELECT public_id FROM admin_sessions WHERE token_hash = :h")
                    .param("h", AdminTokens.sha256(sessionToken.trim())).query(String.class).optional().orElse(null);
            if (publicId != null) deleteSession(publicId);
        }
        if (!blank(refreshToken)) {
            jdbc.sql("DELETE FROM admin_refresh_sessions WHERE token_hash = :h")
                    .param("h", AdminTokens.sha256(refreshToken.trim())).update();
        }
    }

    /**
     * Har admin request pe: session token -> admin. Expire / galat ho to empty, block ho to exception.
     * Expiry 7 din aage (sliding), par max har 5 minute me ek write.
     */
    @Transactional(noRollbackFor = AdminAuthException.class)
    public Optional<AdminPrincipal> authenticate(String sessionToken) {
        if (blank(sessionToken)) return Optional.empty();
        var found = jdbc.sql("""
                SELECT s.public_id, s.last_activity_at, a.id, a.email, a.name, a.role, a.status
                  FROM admin_sessions s JOIN admin_users a ON a.id = s.admin_id
                 WHERE s.token_hash = :h AND s.expires_at > now()
                """).param("h", AdminTokens.sha256(sessionToken.trim()))
                .query((rs, i) -> new Object[] {rs.getString(1), rs.getTimestamp(2).toInstant(),
                        new AdminRow(rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7))})
                .optional();
        if (found.isEmpty()) return Optional.empty();
        String publicId = (String) found.get()[0];
        Instant lastActivity = (Instant) found.get()[1];
        AdminRow admin = (AdminRow) found.get()[2];
        if ("BLOCKED".equals(admin.status())) {
            throw new AdminAuthException(HttpStatus.UNAUTHORIZED, "Your account has been blocked or suspended.");
        }
        if (lastActivity.isBefore(Instant.now().minus(TOUCH_INTERVAL))) {
            jdbc.sql("UPDATE admin_sessions SET last_activity_at = now(), expires_at = :exp WHERE public_id = :p")
                    .param("exp", Timestamp.from(Instant.now().plus(ACCESS_TTL))).param("p", publicId).update();
        }
        return Optional.of(new AdminPrincipal(admin.id(), admin.email(), admin.name(), admin.role(), admin.status(),
                publicId, false));
    }

    /** Is admin ke saare active sessions (naye pehle), current wala marked. */
    public List<Map<String, Object>> listSessions(AdminPrincipal me) {
        return jdbc.sql("""
                SELECT public_id, ip_address, user_agent, created_at, last_activity_at, expires_at
                  FROM admin_sessions WHERE admin_id = :id AND expires_at > now()
                 ORDER BY created_at DESC
                """).param("id", me.id())
                .query((rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("sessionId", rs.getString(1));
                    m.put("userId", me.id());
                    m.put("email", me.email());
                    m.put("userName", displayName(me.name(), me.email()));
                    m.put("role", me.role());
                    m.put("status", me.status());
                    m.put("ipAddress", rs.getString(2));
                    m.put("userAgent", rs.getString(3));
                    m.put("createdAt", rs.getTimestamp(4).toInstant().toString());
                    m.put("lastActivityAt", rs.getTimestamp(5).toInstant().toString());
                    m.put("expiresAt", rs.getTimestamp(6).toInstant().getEpochSecond());
                    m.put("isCurrent", rs.getString(1).equals(me.sessionPublicId()));
                    return m;
                }).list();
    }

    /** Ek session band. Doosre admin ka sirf SUPER_ADMIN band kar sakta hai. */
    @Transactional
    public void revoke(AdminPrincipal me, String publicId) {
        String owner = jdbc.sql("SELECT admin_id FROM admin_sessions WHERE public_id = :p").param("p", publicId)
                .query(String.class).optional().orElse(null);
        if (owner != null && !owner.equals(me.id()) && !me.isSuperAdmin()) {
            throw new AdminAuthException(HttpStatus.FORBIDDEN, "Cannot revoke another admin's session");
        }
        deleteSession(publicId);
    }

    /** Abhi wale ko chhod ke baaki saare band. @return kitne band hue */
    @Transactional
    public int revokeAllExceptCurrent(AdminPrincipal me) {
        List<String> others = jdbc.sql("SELECT public_id FROM admin_sessions WHERE admin_id = :id AND public_id <> :cur")
                .param("id", me.id()).param("cur", me.sessionPublicId() == null ? "" : me.sessionPublicId())
                .query(String.class).list();
        others.forEach(this::deleteSession);
        return others.size();
    }

    // ---------------------------------------------------------------- profile

    /** Profile: id, email, naam, role, status, current session, aakhri login. */
    public Map<String, Object> profile(AdminPrincipal me) {
        Map<String, Object> body = new LinkedHashMap<>();
        String name = me.name() == null ? "" : me.name();
        body.put("id", me.id());
        body.put("email", me.email());
        body.put("userName", name);
        body.put("name", name);
        body.put("role", me.role());
        body.put("status", me.status());
        body.put("sessionId", me.sessionPublicId());
        body.put("lastLogin", jdbc.sql("""
                SELECT created_at, ip_address, user_agent FROM admin_sessions
                 WHERE admin_id = :id ORDER BY created_at DESC LIMIT 1
                """).param("id", me.id())
                .query((rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("at", rs.getTimestamp(1).toInstant().toString());
                    m.put("ip", rs.getString(2));
                    m.put("ua", rs.getString(3));
                    return m;
                }).optional().orElse(null));
        return body;
    }

    /** Apna naam badlo. */
    @Transactional
    public Map<String, Object> updateName(AdminPrincipal me, String rawName) {
        AdminRow admin = findById(me.id())
                .orElseThrow(() -> new AdminAuthException(HttpStatus.NOT_FOUND, "Admin profile not found"));
        String name = rawName == null ? "" : rawName.trim();
        if (!name.isEmpty()) {
            jdbc.sql("UPDATE admin_users SET name = :n, updated_at = now() WHERE id = :id")
                    .param("n", name).param("id", admin.id()).update();
            admin = new AdminRow(admin.id(), admin.email(), name, admin.role(), admin.status());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", admin.id());
        body.put("email", admin.email());
        body.put("userName", admin.name() == null ? "" : admin.name());
        body.put("name", admin.name() == null ? "" : admin.name());
        body.put("role", admin.role());
        body.put("status", admin.status());
        body.put("message", "Profile updated successfully.");
        return body;
    }

    /** Roz ek baar expire hue sessions / OTP saaf. */
    @Scheduled(cron = "0 17 3 * * *")
    @Transactional
    public void cleanupExpired() {
        int s = jdbc.sql("DELETE FROM admin_sessions WHERE expires_at < now()").update();
        int r = jdbc.sql("DELETE FROM admin_refresh_sessions WHERE expires_at < now()").update();
        int o = jdbc.sql("DELETE FROM admin_otps WHERE expires_at < now()").update();
        if (s + r + o > 0) log.info("Admin auth cleanup removed {} sessions, {} refresh, {} OTPs", s, r, o);
    }

    // ---------------------------------------------------------------- helpers

    private String startOtp(String email, String purpose, String userName, String role) {
        String otp = AdminTokens.otp();
        String tempToken = AdminTokens.random("tmp_");
        jdbc.sql("""
                INSERT INTO admin_otps (email, otp_hash, temp_token_hash, purpose, user_name, role, failed_attempts, expires_at)
                VALUES (:email, :otp, :tmp, :purpose, :name, :role, 0, :exp)
                ON CONFLICT (email) DO UPDATE SET otp_hash = EXCLUDED.otp_hash, temp_token_hash = EXCLUDED.temp_token_hash,
                  purpose = EXCLUDED.purpose, user_name = EXCLUDED.user_name, role = EXCLUDED.role,
                  failed_attempts = 0, expires_at = EXCLUDED.expires_at
                """)
                .param("email", email).param("otp", AdminTokens.sha256(otp)).param("tmp", AdminTokens.sha256(tempToken))
                .param("purpose", purpose).param("name", userName).param("role", role)
                .param("exp", Timestamp.from(Instant.now().plus(OTP_TTL)))
                .update();
        sendOtp(email, purpose, otp);
        return tempToken;
    }

    /** OTP email: outbox me (commit ke baad relay -> Kafka -> mail consumer). OTP kabhi log nahi hota. */
    private void sendOtp(String email, String purpose, String otp) {
        mailQueue.queueMail(new MailQueueDto(email, purpose, otp));
        log.info("[ADMIN AUTH] OTP queued ({})", purpose);
    }

    private Tokens issue(AdminRow admin, String ip, String userAgent) {
        String sessionToken = AdminTokens.random("sess_");
        String refreshToken = AdminTokens.random("ref_");
        String publicId = UUID.randomUUID().toString();
        jdbc.sql("""
                INSERT INTO admin_sessions (public_id, token_hash, admin_id, ip_address, user_agent, expires_at)
                VALUES (:p, :h, :a, :ip, :ua, :exp)
                """)
                .param("p", publicId).param("h", AdminTokens.sha256(sessionToken)).param("a", admin.id())
                .param("ip", truncate(ip, 100)).param("ua", truncate(userAgent, 255))
                .param("exp", Timestamp.from(Instant.now().plus(ACCESS_TTL)))
                .update();
        jdbc.sql("""
                INSERT INTO admin_refresh_sessions (token_hash, session_public_id, admin_id, expires_at)
                VALUES (:h, :p, :a, :exp)
                """)
                .param("h", AdminTokens.sha256(refreshToken)).param("p", publicId).param("a", admin.id())
                .param("exp", Timestamp.from(Instant.now().plus(REFRESH_TTL)))
                .update();
        log.info("Admin session created ({})", admin.role());
        return new Tokens(sessionToken, refreshToken);
    }

    private void deleteSession(String publicId) {
        jdbc.sql("DELETE FROM admin_refresh_sessions WHERE session_public_id = :p").param("p", publicId).update();
        jdbc.sql("DELETE FROM admin_sessions WHERE public_id = :p").param("p", publicId).update();
    }

    private Optional<OtpRow> otpByTempToken(String tempToken) {
        return jdbc.sql("""
                SELECT email, otp_hash, purpose, user_name, role, failed_attempts, expires_at
                  FROM admin_otps WHERE temp_token_hash = :h AND expires_at > now()
                """).param("h", AdminTokens.sha256(tempToken.trim()))
                .query((rs, i) -> new OtpRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getInt(6), rs.getTimestamp(7).toInstant()))
                .optional();
    }

    private void deleteOtp(String email) {
        jdbc.sql("DELETE FROM admin_otps WHERE email = :e").param("e", email).update();
    }

    private Optional<AdminRow> findByEmail(String email) {
        return jdbc.sql("SELECT id, email, name, role, status FROM admin_users WHERE lower(email) = :e")
                .param("e", email).query(AdminRow.class).optional();
    }

    private Optional<AdminRow> findById(String id) {
        return jdbc.sql("SELECT id, email, name, role, status FROM admin_users WHERE id = :id")
                .param("id", id).query(AdminRow.class).optional();
    }

    private long adminCount() {
        return jdbc.sql("SELECT count(*) FROM admin_users").query(Long.class).single();
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String displayName(String name, String email) {
        return name == null || name.isBlank() ? email.split("@")[0] : name;
    }
}
