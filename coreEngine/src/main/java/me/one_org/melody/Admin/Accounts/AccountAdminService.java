package me.one_org.melody.Admin.Accounts;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.recombee.api_client.RecombeeClient;
import com.recombee.api_client.api_requests.DeleteUser;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Admin.Auth.AdminPrincipal;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.Body;
import me.one_org.melody.Admin.Common.Counters;

/**
 * /admin/account/* - app users (Django accounts/views.py): list (role / status / search, playlists / likes / devices
 * ginti), admin banana / hatana, block / unblock, delete, device sessions.
 * Role = admin_users me same email ho to uska role, warna USER. Block = status BLOCKED + saare sessions khatam
 * (app ka refresh token chala jaata hai; Spring Security BLOCKED user ko locked maanta hai).
 */
@Service
@Slf4j
public class AccountAdminService {

    private final JdbcClient jdbc;
    private final Counters counters;
    private final RecombeeClient recombee;

    public AccountAdminService(JdbcClient jdbc, Counters counters, RecombeeClient recombee) {
        this.jdbc = jdbc;
        this.counters = counters;
        this.recombee = recombee;
    }

    public Map<String, Object> list(int page, int size, String searchRaw, String roleRaw, String statusRaw) {
        String search = searchRaw == null ? "" : searchRaw.trim();
        String role = roleRaw == null ? "" : roleRaw.trim().toUpperCase();
        String status = statusRaw == null ? "" : statusRaw.trim().toUpperCase();
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (!search.isEmpty()) {
            where.add("(u.email ILIKE :q OR u.user_name ILIKE :q)");
            params.put("q", Body.like(search));
        }
        if (role.equals("ADMIN") || role.equals("SUPER_ADMIN")) {
            where.add("u.email IN (SELECT email FROM admin_users WHERE role = :role)");
            params.put("role", role);
        } else if (role.equals("USER")) {
            where.add("u.email NOT IN (SELECT email FROM admin_users)");
        }
        if (!status.isEmpty() && !status.equals("ALL")) {
            where.add("u.status = :status");
            params.put("status", status);
        }
        String w = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        boolean hasFilters = !search.isEmpty() || (!role.isEmpty() && !role.equals("ALL")) || (!status.isEmpty() && !status.equals("ALL"));
        Map<String, Object> meta = counters.meta("UsersEntity");
        long stored = meta == null ? 0 : ((Number) meta.get("totalCount")).longValue();
        long total = hasFilters || stored <= 0
                ? jdbc.sql("SELECT count(*) FROM users u" + w).params(params).query(Long.class).single() : stored;

        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT u.id, u.user_name, u.email, u.status, u.created_at,
                       coalesce((SELECT a.role FROM admin_users a WHERE a.email = u.email LIMIT 1), 'USER') AS role,
                       (SELECT count(*) FROM user_playlists p WHERE p.user_id = u.id) AS playlists,
                       (SELECT count(*) FROM user_favourite_songs f WHERE f.user_id = u.id) AS likes,
                       (SELECT count(*) FROM sessions s WHERE s.user_id = u.id) AS devices
                  FROM users u""" + w + " ORDER BY u.created_at DESC LIMIT :l OFFSET :o")
                .params(params).param("l", size).param("o", page * size).query().listOfRows();
        List<Map<String, Object>> content = rows.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.get("id"));
            m.put("userName", r.get("user_name"));
            m.put("email", r.get("email"));
            m.put("role", r.get("role"));
            m.put("status", r.get("status"));
            m.put("createdAt", AdminJson.seconds(r.get("created_at")));
            m.put("playlistCount", ((Number) r.get("playlists")).intValue());
            m.put("likeCount", ((Number) r.get("likes")).intValue());
            m.put("deviceCount", ((Number) r.get("devices")).intValue());
            return m;
        }).toList();

        Map<String, Object> md = new LinkedHashMap<>();
        md.put("id", meta == null ? "UsersEntity" : meta.get("id"));
        md.put("entityName", "UsersEntity");
        md.put("totalCount", total);
        md.put("activeCount", meta == null ? total : meta.get("activeCount"));
        md.put("blockedCount", meta == null ? 0 : meta.get("blockedCount"));
        md.put("deletedCount", meta == null ? 0 : meta.get("deletedCount"));
        return AdminJson.page(content, page, size, md);
    }

    /** User ko ADMIN banao (sirf Super Admin). */
    @Transactional
    public void upgrade(String email) {
        Map<String, Object> u = user(email);
        String role = adminRole(email);
        if (role != null) throw AdminApiException.conflict("User is already an Admin or Super Admin");
        jdbc.sql("""
                INSERT INTO admin_users (id, email, name, role, status, created_at, updated_at)
                VALUES (:id, :email, :name, 'ADMIN', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """).param("id", u.get("id")).param("email", u.get("email")).param("name", u.get("user_name")).update();
    }

    /** Admin ko wapas user (sirf Super Admin). */
    public void demote(String email) {
        user(email);
        String role = adminRole(email);
        if (role == null) throw AdminApiException.badRequest("User is not an Admin");
        if (role.equals("SUPER_ADMIN")) throw AdminApiException.conflict("Super Admin cannot be demoted");
        jdbc.sql("DELETE FROM admin_users WHERE email = :e").param("e", email).update();
    }

    @Transactional
    public void block(String email, AdminPrincipal by) {
        Map<String, Object> u = user(email);
        String role = adminRole(email);
        if ("SUPER_ADMIN".equals(role)) throw AdminApiException.conflict("Super Admin cannot be blocked");
        if ("ADMIN".equals(role) && (by == null || !by.isSuperAdmin())) {
            throw new AdminApiException(HttpStatus.FORBIDDEN, Map.of("error", "Only Super Admin can block another Admin"));
        }
        String old = (String) u.get("status");
        if ("BLOCKED".equals(old)) return;
        jdbc.sql("UPDATE users SET status = 'BLOCKED' WHERE id = :id").param("id", u.get("id")).update();
        if (role != null) jdbc.sql("UPDATE admin_users SET status = 'BLOCKED' WHERE email = :e").param("e", email).update();
        jdbc.sql("DELETE FROM sessions WHERE user_id = :id").param("id", u.get("id")).update();
        counters.transition("UsersEntity", old, "BLOCKED");
    }

    @Transactional
    public void unblock(String email, AdminPrincipal by) {
        Map<String, Object> u = user(email);
        String role = adminRole(email);
        if ("ADMIN".equals(role) && (by == null || !by.isSuperAdmin())) {
            throw new AdminApiException(HttpStatus.FORBIDDEN, Map.of("error", "Only Super Admin can unblock an Admin"));
        }
        String old = (String) u.get("status");
        if ("ACTIVE".equals(old)) return;
        jdbc.sql("UPDATE users SET status = 'ACTIVE' WHERE id = :id").param("id", u.get("id")).update();
        if (role != null) jdbc.sql("UPDATE admin_users SET status = 'ACTIVE' WHERE email = :e").param("e", email).update();
        counters.transition("UsersEntity", old, "ACTIVE");
    }

    /** User poora hatao (sirf Super Admin; khud ko nahi). */
    public void delete(String email, AdminPrincipal by) {
        Map<String, Object> u = user(email);
        String role = adminRole(email);
        if ("SUPER_ADMIN".equals(role) && by != null && u.get("id").equals(by.id())) {
            throw AdminApiException.badRequest("Super Admin cannot delete their own account");
        }
        try {
            recombee.send(new DeleteUser((String) u.get("id")));
        } catch (Exception e) {
            log.warn("Recombee user delete failed: {}", e.getMessage());
        }
        jdbc.sql("DELETE FROM sessions WHERE user_id = :id").param("id", u.get("id")).update();
        counters.decrement("UsersEntity", (String) u.get("status"));
        if (role != null) jdbc.sql("DELETE FROM admin_users WHERE email = :e").param("e", email).update();
        jdbc.sql("DELETE FROM users WHERE id = :id").param("id", u.get("id")).update();
    }

    public Map<String, Object> sessions(String email) {
        Map<String, Object> u = user(email);
        List<Map<String, Object>> rows = jdbc.sql("SELECT * FROM sessions WHERE user_id = :id ORDER BY updated_at DESC")
                .param("id", u.get("id")).query().listOfRows();
        List<Map<String, Object>> list = rows.stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.get("id"));
            m.put("deviceId", s.get("device_id"));
            m.put("deviceName", s.get("device_name"));
            m.put("ipAddress", s.get("ip_address"));
            m.put("location", s.get("location"));
            m.put("lastActiveAt", AdminJson.seconds(s.get("last_active_at")));
            m.put("expiresAt", AdminJson.seconds(s.get("expires_at")));
            m.put("createdAt", AdminJson.seconds(s.get("created_at")));
            m.put("updatedAt", AdminJson.seconds(s.get("updated_at")));
            return m;
        }).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("email", u.get("email"));
        out.put("userId", u.get("id"));
        out.put("sessions", list);
        return out;
    }

    public Map<String, Object> revokeSession(String email, String sessionId) {
        Map<String, Object> u = user(email);
        int n = jdbc.sql("DELETE FROM sessions WHERE user_id = :u AND id = :s").param("u", u.get("id")).param("s", sessionId).update();
        if (n == 0) throw AdminApiException.notFound("Session not found");
        return Map.of("message", "Session " + sessionId + " revoked successfully");
    }

    public Map<String, Object> revokeAll(String email) {
        Map<String, Object> u = user(email);
        int n = jdbc.sql("DELETE FROM sessions WHERE user_id = :u").param("u", u.get("id")).update();
        return Map.of("message", "Revoked " + n + " session(s) for " + u.get("email"));
    }

    private Map<String, Object> user(String email) {
        return jdbc.sql("SELECT * FROM users WHERE email = :e").param("e", email).query().listOfRows().stream().findFirst()
                .orElseThrow(AdminApiException::notFound);
    }

    private String adminRole(String email) {
        return jdbc.sql("SELECT role FROM admin_users WHERE email = :e LIMIT 1").param("e", email).query(String.class)
                .optional().orElse(null);
    }
}
