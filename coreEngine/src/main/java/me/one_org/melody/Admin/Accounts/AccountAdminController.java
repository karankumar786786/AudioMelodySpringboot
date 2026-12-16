package me.one_org.melody.Admin.Accounts;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import me.one_org.melody.Admin.Auth.AdminPrincipal;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Body;

/** /admin/account/* (Django accounts/urls.py). Email path me URL-encoded aata hai; ".com" kat na jaaye isliye {email:.+}. */
@RestController
public class AccountAdminController {

    private final AccountAdminService accounts;

    public AccountAdminController(AccountAdminService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/admin/account")
    public Map<String, Object> list(@RequestParam Map<String, String> q) {
        return accounts.list(Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20), q.get("search"),
                q.get("role"), q.get("status"));
    }

    @GetMapping("/admin/account/{email:.+}/sessions")
    public Map<String, Object> sessions(@PathVariable String email) {
        return accounts.sessions(email);
    }

    @PostMapping("/admin/account/{email:.+}/sessions/revoke-all")
    public Map<String, Object> revokeAll(@PathVariable String email) {
        return accounts.revokeAll(email);
    }

    @DeleteMapping("/admin/account/{email:.+}/sessions/{sessionId}")
    public Map<String, Object> revoke(@PathVariable String email, @PathVariable String sessionId) {
        return accounts.revokeSession(email, sessionId);
    }

    @PostMapping("/admin/account/{email:.+}/block")
    public ResponseEntity<Void> block(@PathVariable String email, @AuthenticationPrincipal AdminPrincipal admin) {
        accounts.block(email, admin);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/admin/account/{email:.+}/unblock")
    public ResponseEntity<Void> unblock(@PathVariable String email, @AuthenticationPrincipal AdminPrincipal admin) {
        accounts.unblock(email, admin);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/admin/account/{email:.+}/demote")
    public ResponseEntity<Void> demote(@PathVariable String email) {
        AdminApiException.requireSuperAdmin();
        accounts.demote(email);
        return ResponseEntity.ok().build();
    }

    /** User hatao (sirf Super Admin): DELETE /admin/account/{email}, aur /delete (DELETE ya POST). */
    @RequestMapping(path = {"/admin/account/{email:.+}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public ResponseEntity<Void> delete(@PathVariable String email, @AuthenticationPrincipal AdminPrincipal admin) {
        AdminApiException.requireSuperAdmin();
        accounts.delete(email, admin);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/admin/account/{email:.+}")
    public ResponseEntity<Void> deleteDirect(@PathVariable String email, @AuthenticationPrincipal AdminPrincipal admin) {
        return delete(email, admin);
    }

    /** POST /admin/account/{email} = ADMIN banao (sirf Super Admin). */
    @PostMapping("/admin/account/{email:.+}")
    public ResponseEntity<Void> upgrade(@PathVariable String email) {
        AdminApiException.requireSuperAdmin();
        accounts.upgrade(email);
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }
}
