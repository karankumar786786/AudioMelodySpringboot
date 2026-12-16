package me.one_org.melody.Admin.Jobs;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Body;

/** /admin/jobs/* aur /admin/delete-jobs/* (Django jobs/urls.py). Fixed routes {id} wale se pehle match hote hain. */
@RestController
public class JobAdminController {

    private final JobAdminService jobs;
    private final DeleteJobAdminService deleteJobs;

    public JobAdminController(JobAdminService jobs, DeleteJobAdminService deleteJobs) {
        this.jobs = jobs;
        this.deleteJobs = deleteJobs;
    }

    // ---- Upload jobs ----

    @GetMapping("/admin/jobs/summary")
    public Map<String, Object> summary() { return jobs.summary(); }

    @GetMapping("/admin/jobs/queues")
    public Map<String, Object> queues() { return jobs.queues(); }

    @GetMapping("/admin/jobs/active")
    public Object active(@RequestParam(required = false) String page, @RequestParam(required = false) String size) {
        return jobs.active(page, size);
    }

    @PostMapping({"/admin/jobs/sync-metadata", "/admin/sync-metadata", "/admin/metadata/sync"})
    public Map<String, Object> syncMetadata() {
        AdminApiException.requireSuperAdmin();
        return jobs.syncMetadata();
    }

    @DeleteMapping("/admin/jobs/failed")
    public Map<String, Object> deleteAllFailed() {
        AdminApiException.requireSuperAdmin();
        return jobs.deleteAllFailed();
    }

    @GetMapping("/admin/jobs")
    public Map<String, Object> list(@RequestParam Map<String, String> q) {
        return jobs.list(q.get("status"), q.get("stage"), q.get("search"),
                Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20));
    }

    @GetMapping("/admin/jobs/status/{status}")
    public Map<String, Object> byStatus(@PathVariable String status, @RequestParam Map<String, String> q) {
        return jobs.list(status, q.get("stage"), q.get("search"),
                Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20));
    }

    @GetMapping({"/admin/jobs/pending", "/admin/jobs/processing", "/admin/jobs/completed"})
    public Map<String, Object> fixedStatus(jakarta.servlet.http.HttpServletRequest req, @RequestParam Map<String, String> q) {
        String status = req.getRequestURI().substring(req.getRequestURI().lastIndexOf('/') + 1);
        return byStatus(status, q);
    }

    @PostMapping("/admin/jobs/{id}/retry")
    public ResponseEntity<Object> retry(@PathVariable String id) {
        JobAdminService.Result r = jobs.retry(id);
        return ResponseEntity.status(r.status()).body(r.body());
    }

    @PostMapping("/admin/jobs/{id}/recover-media")
    public ResponseEntity<Object> recoverMedia(@PathVariable String id, @RequestBody Map<String, Object> body) {
        JobAdminService.Result r = jobs.recoverMedia(id, body);
        return ResponseEntity.status(r.status()).body(r.body());
    }

    @GetMapping("/admin/jobs/{id}")
    public Map<String, Object> detail(@PathVariable String id) { return jobs.detail(id); }

    @DeleteMapping("/admin/jobs/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        jobs.delete(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Delete jobs ----

    @GetMapping("/admin/delete-jobs/summary")
    public Map<String, Object> deleteSummary() { return deleteJobs.summary(); }

    @GetMapping("/admin/delete-jobs/active")
    public Object deleteActive(@RequestParam(required = false) String page, @RequestParam(required = false) String size) {
        return deleteJobs.active(page, size);
    }

    @GetMapping("/admin/delete-jobs")
    public Map<String, Object> deleteList(@RequestParam Map<String, String> q) {
        return deleteJobs.list(q.get("status"), q.get("stage"), q.get("entityType"), q.get("search"),
                Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20));
    }

    @GetMapping("/admin/delete-jobs/status/{status}")
    public Map<String, Object> deleteByStatus(@PathVariable String status, @RequestParam Map<String, String> q) {
        return deleteJobs.list(status, q.get("stage"), q.get("entityType"), q.get("search"),
                Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20));
    }

    @GetMapping({"/admin/delete-jobs/pending", "/admin/delete-jobs/in-progress", "/admin/delete-jobs/failed",
            "/admin/delete-jobs/completed"})
    public Map<String, Object> deleteFixedStatus(jakarta.servlet.http.HttpServletRequest req, @RequestParam Map<String, String> q) {
        String status = req.getRequestURI().substring(req.getRequestURI().lastIndexOf('/') + 1).replace('-', '_');
        return deleteByStatus(status, q);
    }

    @PostMapping("/admin/delete-jobs/{id}/retry")
    public Map<String, Object> deleteRetry(@PathVariable String id) { return deleteJobs.retry(id); }

    @GetMapping("/admin/delete-jobs/{id}")
    public Map<String, Object> deleteDetail(@PathVariable String id) { return deleteJobs.detail(id); }

    @DeleteMapping("/admin/delete-jobs/{id}")
    public ResponseEntity<Void> deleteRecord(@PathVariable String id) {
        deleteJobs.delete(id);
        return ResponseEntity.noContent().build();
    }
}
