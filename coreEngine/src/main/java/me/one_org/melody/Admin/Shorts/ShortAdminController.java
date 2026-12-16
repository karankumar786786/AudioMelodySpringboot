package me.one_org.melody.Admin.Shorts;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import me.one_org.melody.Admin.Auth.AdminPrincipal;
import me.one_org.melody.Admin.Common.Body;

/** /admin/shorts/* aur pipeline ke /webhook/short/* callbacks. Fixed routes {id} wale se pehle. */
@RestController
public class ShortAdminController {

    private final ShortAdminService shorts;

    public ShortAdminController(ShortAdminService shorts) {
        this.shorts = shorts;
    }

    @GetMapping("/admin/shorts/upload-url")
    public Map<String, Object> uploadUrl(@RequestParam(required = false) String contentType) {
        return shorts.uploadUrl(contentType);
    }

    @PostMapping("/admin/shorts/upload-url")
    public Map<String, Object> uploadUrlPost(@RequestBody(required = false) Map<String, Object> body) {
        return shorts.uploadUrl(Body.str(body, "contentType"));
    }

    @GetMapping("/admin/shorts/summary")
    public Map<String, Object> summary() {
        return shorts.summary();
    }

    @GetMapping("/admin/shorts/reports")
    public Map<String, Object> reports(@RequestParam Map<String, String> q) {
        return shorts.reports(q.get("page"), q.get("size"), q.get("resolved"));
    }

    @PostMapping("/admin/shorts/reports/{reportId}/resolve")
    public Map<String, Object> resolve(@PathVariable String reportId, @RequestBody(required = false) Map<String, Object> body) {
        return shorts.resolveReport(reportId, Body.str(body, "action"));
    }

    @PostMapping("/admin/shorts/ban/{userId}")
    public Map<String, Object> ban(@PathVariable String userId, @RequestBody(required = false) Map<String, Object> body) {
        return shorts.ban(userId, body == null ? null : body.get("days"), false);
    }

    @DeleteMapping("/admin/shorts/ban/{userId}")
    public Map<String, Object> unban(@PathVariable String userId) {
        return shorts.ban(userId, null, true);
    }

    @GetMapping("/admin/shorts")
    public Map<String, Object> list(@RequestParam Map<String, String> q) {
        return shorts.list(q.get("page"), q.get("size"), q.get("status"), q.get("owner"), q.get("reported"),
                q.get("songId"), q.get("search"));
    }

    @PostMapping("/admin/shorts")
    public ResponseEntity<Map<String, Object>> create(@AuthenticationPrincipal AdminPrincipal admin,
                                                      @RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(shorts.create(admin == null ? "" : admin.id(), body));
    }

    @PostMapping("/admin/shorts/{id}/hide")
    public Map<String, Object> hide(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        return shorts.hide(id, Body.str(body, "reason"));
    }

    @PostMapping("/admin/shorts/{id}/unhide")
    public Map<String, Object> unhide(@PathVariable String id) {
        return shorts.unhide(id);
    }

    @GetMapping("/admin/shorts/{id}")
    public Map<String, Object> get(@PathVariable String id) {
        return shorts.get(id);
    }

    @PatchMapping("/admin/shorts/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return shorts.update(id, body);
    }

    @DeleteMapping("/admin/shorts/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        shorts.delete(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Pipeline callbacks (X-API-KEY) ----

    @PostMapping("/webhook/short/{id}/processed")
    public Map<String, Object> processed(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        return shorts.processed(id, body);
    }

    @PostMapping("/webhook/short/{id}/failed")
    public Map<String, Object> failed(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        return shorts.failed(id, body);
    }
}
