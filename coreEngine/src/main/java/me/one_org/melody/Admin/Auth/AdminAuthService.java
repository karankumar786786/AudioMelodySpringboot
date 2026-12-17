package me.one_org.melody.Admin.Auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Queue.MailQueueDto;
import me.one_org.melody.Queue.MailQueue;
import me.one_org.melody.Services.General.StateKv;

/**
 * Admin login (pehle Django adminBackend me tha): email -> OTP -> session.
 *
 * <p>Admin accounts Postgres (admin_users) me; sessions, refresh tokens aur OTP Redis me (StateKv, TTL se khud mitte hain).
 * Asli token kabhi save nahi hote, sirf SHA-256 hash.
 * Access session 7 din ka (har request pe aage badhta hai), refresh 30 din ka; refresh pe dono naye (rotation).
 *
 * <p>Redis keys ("state:" ke neeche): admin:otp:{email}, admin:otp:temp:{tempHash} -> email,
 * admin:sess:{tokenHash}, admin:sess:id:{publicId} -> tokenHash, admin:sessions:{adminId} (set of publicIds),
 * admin:refresh:{hash}, admin:refresh:id:{publicId} -> hash, admin:lastlogin:{adminId}.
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
    /** Session ki expiry har request pe nahi, itne gap ke baad aage badhao (Redis writes kam). */
    static final Duration TOUCH_INTERVAL = Duration.ofMinutes(5);
    /** Profile pe "aakhri login" kitne din yaad rahe. */
    static final Duration LAST_LOGIN_TTL = Duration.ofDays(365);

    private final JdbcClient jdbc;
    private final MailQueue mailQueue;
    private final StateKv kv;

    public AdminAuthService(JdbcClient jdbc, MailQueue mailQueue, StateKv kv) {
        this.jdbc = jdbc;
        this.mailQueue = mailQueue;
        this.kv = kv;
    }

    /** Login / refresh ke baad milne wale tokens (cookies me jaate hain; scripts ke liye body me bhi). */
    public record Tokens(String sessionId, String refreshSessionId) {}

    record AdminRow(String id, String email, String name, String role, String status) {}

    record OtpRow(String email, String otpHash, String tempHash, String purpose, String userName, String role,
                  int failedAttempts) {}

    record SessionRow(String publicId, String adminId, String ipAddress, String userAgent, Instant createdAt,
                      Instant lastActivityAt, Instant expiresAt) {}

    record RefreshRow(String publicId, String adminId) {}

    record LastLogin(Instant at, String ip, String ua) {}

    // ---------------------------------------------------------------- login / register / OTP

    /** Admin hai to OTP bhejo aur temp token lautao. */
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
    public String resend(String tempToken) {
        if (blank(tempToken)) throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Missing temporary verification token.");
        OtpRow row = otpByTempToken(tempToken)
                .orElseThrow(() -> new AdminAuthException(HttpStatus.BAD_REQUEST, "Verification session has expired."));
        String otp = AdminTokens.otp();
        saveOtp(new OtpRow(row.email(), AdminTokens.sha256(otp), row.tempHash(), row.purpose(), row.userName(), row.role(), 0));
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
            // TTL wahi rehta hai jo bacha tha (galat try se OTP lamba nahi chalta)
            Duration left = kv.ttl(otpKey(row.email()));
            kv.put(otpKey(row.email()), new OtpRow(row.email(), row.otpHash(), row.tempHash(), row.purpose(),
                    row.userName(), row.role(), failed), left);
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
    public Tokens refresh(String refreshToken, String ip, String userAgent) {
        if (blank(refreshToken)) {
            throw new AdminAuthException(HttpStatus.BAD_REQUEST, "Refresh session ID is required.", Map.of(), true);
        }
        String hash = AdminTokens.sha256(refreshToken.trim());
        RefreshRow row = kv.get("admin:refresh:" + hash, RefreshRow.class)
                .orElseThrow(() -> new AdminAuthException(HttpStatus.UNAUTHORIZED,
                        "Refresh session has expired or is invalid. Please log in again.", Map.of(), true));
        deleteSession(row.publicId(), row.adminId());
        kv.delete("admin:refresh:" + hash);
        AdminRow admin = findById(row.adminId()).orElse(null);
        if (admin == null || "BLOCKED".equals(admin.status())) {
            throw new AdminAuthException(HttpStatus.FORBIDDEN, "Admin session revoked or account suspended.", Map.of(), true);
        }
        return issue(admin, ip, userAgent);
    }

    /** Session aur refresh dono band (jo mile). */
    public void logout(String sessionToken, String refreshToken) {
        if (!blank(sessionToken)) {
            kv.get("admin:sess:" + AdminTokens.sha256(sessionToken.trim()), SessionRow.class)
                    .ifPresent(s -> deleteSession(s.publicId(), s.adminId()));
        }
        if (!blank(refreshToken)) {
            kv.delete("admin:refresh:" + AdminTokens.sha256(refreshToken.trim()));
        }
    }

    /**
     * Har admin request pe: session token -> admin. Expire / galat ho to empty, block ho to exception.
     * Expiry 7 din aage (sliding), par max har 5 minute me ek write.
     */
    public Optional<AdminPrincipal> authenticate(String sessionToken) {
        if (blank(sessionToken)) return Optional.empty();
        String hash = AdminTokens.sha256(sessionToken.trim());
        SessionRow s = kv.get("admin:sess:" + hash, SessionRow.class).orElse(null);
        if (s == null) return Optional.empty();
        AdminRow admin = findById(s.adminId()).orElse(null);
        if (admin == null) return Optional.empty();
        if ("BLOCKED".equals(admin.status())) {
            throw new AdminAuthException(HttpStatus.UNAUTHORIZED, "Your account has been blocked or suspended.");
        }
        if (s.lastActivityAt().isBefore(Instant.now().minus(TOUCH_INTERVAL))) {
            Instant now = Instant.now();
            kv.put("admin:sess:" + hash, new SessionRow(s.publicId(), s.adminId(), s.ipAddress(), s.userAgent(),
                    s.createdAt(), now, now.plus(ACCESS_TTL)), ACCESS_TTL);
            kv.put("admin:sess:id:" + s.publicId(), hash, ACCESS_TTL);
            kv.addToSet("admin:sessions:" + s.adminId(), s.publicId(), ACCESS_TTL);
        }
        return Optional.of(new AdminPrincipal(admin.id(), admin.email(), admin.name(), admin.role(), admin.status(),
                s.publicId(), false));
    }

    /** Is admin ke saare active sessions (naye pehle), current wala marked. */
    public List<Map<String, Object>> listSessions(AdminPrincipal me) {
        return sessionsOf(me.id()).stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sessionId", s.publicId());
            m.put("userId", me.id());
            m.put("email", me.email());
            m.put("userName", displayName(me.name(), me.email()));
            m.put("role", me.role());
            m.put("status", me.status());
            m.put("ipAddress", s.ipAddress());
            m.put("userAgent", s.userAgent());
            m.put("createdAt", s.createdAt().toString());
            m.put("lastActivityAt", s.lastActivityAt().toString());
            m.put("expiresAt", s.expiresAt().getEpochSecond());
            m.put("isCurrent", s.publicId().equals(me.sessionPublicId()));
            return m;
        }).toList();
    }

    /** Ek session band. Doosre admin ka sirf SUPER_ADMIN band kar sakta hai. */
    public void revoke(AdminPrincipal me, String publicId) {
        String owner = sessionById(publicId).map(SessionRow::adminId).orElse(null);
        if (owner != null && !owner.equals(me.id()) && !me.isSuperAdmin()) {
            throw new AdminAuthException(HttpStatus.FORBIDDEN, "Cannot revoke another admin's session");
        }
        deleteSession(publicId, owner);
    }

    /** Abhi wale ko chhod ke baaki saare band. @return kitne band hue */
    public int revokeAllExceptCurrent(AdminPrincipal me) {
        List<String> others = sessionsOf(me.id()).stream().map(SessionRow::publicId)
                .filter(p -> !p.equals(me.sessionPublicId())).toList();
        others.forEach(p -> deleteSession(p, me.id()));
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
        body.put("lastLogin", kv.get("admin:lastlogin:" + me.id(), LastLogin.class).map(l -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("at", l.at().toString());
            m.put("ip", l.ip());
            m.put("ua", l.ua());
            return m;
        }).orElse(null));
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

    // ---------------------------------------------------------------- helpers

    private String startOtp(String email, String purpose, String userName, String role) {
        String otp = AdminTokens.otp();
        String tempToken = AdminTokens.random("tmp_");
        // Is email ka purana OTP (aur uska temp token) hatao - ek waqt me ek hi chalta hai
        kv.get(otpKey(email), OtpRow.class).ifPresent(old -> kv.delete("admin:otp:temp:" + old.tempHash()));
        saveOtp(new OtpRow(email, AdminTokens.sha256(otp), AdminTokens.sha256(tempToken), purpose, userName, role, 0));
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
        String sessionHash = AdminTokens.sha256(sessionToken);
        String refreshHash = AdminTokens.sha256(refreshToken);
        Instant now = Instant.now();
        String ipT = truncate(ip, 100);
        String uaT = truncate(userAgent, 255);
        kv.put("admin:sess:" + sessionHash, new SessionRow(publicId, admin.id(), ipT, uaT, now, now, now.plus(ACCESS_TTL)),
                ACCESS_TTL);
        kv.put("admin:sess:id:" + publicId, sessionHash, ACCESS_TTL);
        kv.addToSet("admin:sessions:" + admin.id(), publicId, ACCESS_TTL);
        kv.put("admin:refresh:" + refreshHash, new RefreshRow(publicId, admin.id()), REFRESH_TTL);
        kv.put("admin:refresh:id:" + publicId, refreshHash, REFRESH_TTL);
        kv.put("admin:lastlogin:" + admin.id(), new LastLogin(now, ipT, uaT), LAST_LOGIN_TTL);
        log.info("Admin session created ({})", admin.role());
        return new Tokens(sessionToken, refreshToken);
    }

    /** Session aur uska refresh token dono band. adminId pata na ho to null (set se hatana skip). */
    private void deleteSession(String publicId, String adminId) {
        if (publicId == null) return;
        kv.get("admin:sess:id:" + publicId, String.class).ifPresent(h -> kv.delete("admin:sess:" + h));
        kv.get("admin:refresh:id:" + publicId, String.class).ifPresent(h -> kv.delete("admin:refresh:" + h));
        kv.delete("admin:sess:id:" + publicId, "admin:refresh:id:" + publicId);
        if (adminId != null) kv.removeFromSet("admin:sessions:" + adminId, publicId);
    }

    private Optional<SessionRow> sessionById(String publicId) {
        return kv.get("admin:sess:id:" + publicId, String.class)
                .flatMap(h -> kv.get("admin:sess:" + h, SessionRow.class));
    }

    /** Admin ke zinda sessions, naye pehle; expire ho chuke ids set se saaf. */
    private List<SessionRow> sessionsOf(String adminId) {
        String set = "admin:sessions:" + adminId;
        List<SessionRow> out = kv.members(set).stream().map(p -> {
            Optional<SessionRow> s = sessionById(p);
            if (s.isEmpty()) kv.removeFromSet(set, p);
            return s.orElse(null);
        }).filter(Objects::nonNull).sorted(Comparator.comparing(SessionRow::createdAt).reversed()).toList();
        return out;
    }

    private static String otpKey(String email) {
        return "admin:otp:" + email;
    }

    private void saveOtp(OtpRow row) {
        kv.put(otpKey(row.email()), row, OTP_TTL);
        kv.put("admin:otp:temp:" + row.tempHash(), row.email(), OTP_TTL);
    }

    private Optional<OtpRow> otpByTempToken(String tempToken) {
        String tempHash = AdminTokens.sha256(tempToken.trim());
        return kv.get("admin:otp:temp:" + tempHash, String.class)
                .flatMap(email -> kv.get(otpKey(email), OtpRow.class))
                .filter(row -> row.tempHash().equals(tempHash));
    }

    private void deleteOtp(String email) {
        kv.get(otpKey(email), OtpRow.class).ifPresent(old -> kv.delete("admin:otp:temp:" + old.tempHash()));
        kv.delete(otpKey(email));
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
