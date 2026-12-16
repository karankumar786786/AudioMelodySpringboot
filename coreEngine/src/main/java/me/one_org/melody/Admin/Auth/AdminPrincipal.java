package me.one_org.melody.Admin.Auth;

import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Logged-in admin (ya andar ki service, jaise audioProcessing webhooks).
 * role: ADMIN ya SUPER_ADMIN. Service hamesha ADMIN hoti hai - SUPER_ADMIN sirf insaan admins ke liye.
 * sessionPublicId: is request ka session (session list me "current" dikhane ke liye); service ke liye null.
 */
public record AdminPrincipal(String id, String email, String name, String role, String status,
                             String sessionPublicId, boolean service) {

    public boolean isSuperAdmin() {
        return "SUPER_ADMIN".equals(role);
    }

    /** Spring Security roles: SUPER_ADMIN ke paas ADMIN bhi hai. */
    public List<GrantedAuthority> authorities() {
        return isSuperAdmin()
                ? List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"), new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    /** audioProcessing jaisi andar ki service (API key se). */
    static AdminPrincipal serviceAccount() {
        return new AdminPrincipal("system-api", "system@internal", "Internal Service Worker", "ADMIN", "ACTIVE", null, true);
    }
}
