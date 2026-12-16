package me.one_org.melody.Admin.Webhooks;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.S3Files;

/**
 * /webhook/* (Django webhooks/urls.py): admin website ke upload URLs, aur audioProcessing ke callbacks (X-API-KEY).
 * Sab admin security chain ke peeche - upload URLs kabhi bina login ke nahi milne chahiye.
 */
@RestController
public class WebhookController {

    private final JobWebhookService jobs;
    private final DeleteWebhookService deletes;
    private final S3Files s3;
    private final ImageKit imageKit;

    public WebhookController(JobWebhookService jobs, DeleteWebhookService deletes, S3Files s3, ImageKit imageKit) {
        this.jobs = jobs;
        this.deletes = deletes;
        this.s3 = s3;
        this.imageKit = imageKit;
    }

    // ---- Upload ke presigned URLs / ImageKit params ----

    @GetMapping({"/webhook/internal/song-upload-url", "/webhook/internal/video-upload-url"})
    public Map<String, Object> uploadUrl() {
        String key = UUID.randomUUID().toString();
        return Map.of("key", key, "preSignedUrl", s3.presignTempUpload(key));
    }

    @GetMapping({"/webhook/internal/image-upload-param", "/webhook/internal/video-upload-param"})
    public Map<String, Object> imageKitParams() {
        return imageKit.uploadParams();
    }

    // ---- Upload job callbacks ----

    @GetMapping("/webhook/job/{id}")
    public Map<String, Object> job(@PathVariable String id) {
        return jobs.detail(id);
    }

    @PostMapping("/webhook/job/{id}/transcoding-started")
    public ResponseEntity<Void> transcodingStarted(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        jobs.transcodingStarted(id, body);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/webhook/job/{id}/transcoded")
    public ResponseEntity<Void> transcoded(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        jobs.transcoded(id, body);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/webhook/job/{id}/audio-features")
    public Map<String, Object> audioFeatures(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        return jobs.audioFeatures(id, body);
    }

    @PostMapping("/webhook/job/{id}/save-recommendation")
    public ResponseEntity<Void> saveRecommendation(@PathVariable String id) {
        jobs.saveRecommendation(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/webhook/job/{id}/save-search")
    public Map<String, Object> saveSearch(@PathVariable String id) {
        return jobs.saveSearch(id);
    }

    @PostMapping("/webhook/job/{id}/finalize")
    public ResponseEntity<Map<String, Object>> finalizeJob(@PathVariable String id) {
        Map<String, Object> body = jobs.finalizeJob(id);
        return body == null ? ResponseEntity.ok().build() : ResponseEntity.ok(body);
    }

    @PostMapping("/webhook/job/{id}/failed")
    public ResponseEntity<Void> failed(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        jobs.failed(id, body);
        return ResponseEntity.ok().build();
    }

    // ---- Delete chain callbacks ----

    @PostMapping("/webhook/delete/{type}/{id}/{step}")
    public ResponseEntity<Void> deleteStep(@PathVariable String type, @PathVariable String id, @PathVariable String step,
                                           @RequestParam(required = false) String deleteJobId,
                                           @RequestBody(required = false) Map<String, Object> body) {
        switch (step) {
            case "delete-search" -> deletes.deleteSearch(type, id, deleteJobId);
            case "delete-recommendation" -> deletes.deleteRecommendation(type, id, deleteJobId);
            case "delete-imagekit" -> deletes.deleteImageKit(type, id, deleteJobId);
            case "delete-s3" -> deletes.deleteS3(type, id, deleteJobId);
            case "hard-delete" -> deletes.hardDelete(type, id, deleteJobId);
            case "failed" -> deletes.failed(type, id, deleteJobId, body);
            default -> { return ResponseEntity.notFound().build(); }
        }
        return ResponseEntity.ok().build();
    }
}
