package me.one_org.melody.Admin.Common;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Shorts.ShortEvents;

/**
 * Media pipeline (audioProcessing, Inngest ke through) ko kaam dena - Django inngest_service.py +
 * redis_service.queue_audio_processing / queue_delete_event jaisa.
 *  - audio/fetchjob       : upload job shuru (transcode -> features -> search -> recommendation -> finalize)
 *  - audio/delete.algolia : delete chain shuru (Algolia -> Recombee -> ImageKit -> S3 -> hard delete)
 *  - audio/job.cancel     : chal raha job roko
 * Event id me attempt number hota hai, warna Inngest ka 24 ghante ka dedupe retry ko chupchaap gira deta.
 * Bhejna fail ho to false (Django jaisa) - job row bani rehti hai, admin "retry" se dobara bhej sakta hai.
 */
@Component
@Slf4j
public class Pipeline {

    private final ShortEvents inngest;
    private final JdbcClient jdbc;
    private final Counters counters;

    public Pipeline(ShortEvents inngest, JdbcClient jdbc, Counters counters) {
        this.inngest = inngest;
        this.jdbc = jdbc;
        this.counters = counters;
    }

    /** Upload job ko pipeline me bhejo. */
    public boolean startAudioJob(String jobId, Integer attempt) {
        String a = attempt == null ? String.valueOf(System.currentTimeMillis() / 1000) : attempt.toString();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("jobId", jobId);
        data.put("attempt", attempt);
        return send("audio/fetchjob", data, "job-" + jobId + "-" + a);
    }

    public boolean cancelJob(String jobId) {
        return send("audio/job.cancel", Map.of("jobId", jobId), null);
    }

    /**
     * Delete chain shuru karo: delete_jobs row banao (ya deleteJobId wali dobara PENDING karo) aur event bhejo.
     * entity me: entityType, entityId, entityTitle, songKey, imageKey, coverImageKey, videoKey, fullVideoKey, deleteJobId (optional).
     */
    public String startDelete(Map<String, Object> entity) {
        String jobId = entity.get("deleteJobId") instanceof String s && !s.isBlank() ? s : UUID.randomUUID().toString();
        Map<String, Object> existing = jdbc.sql("SELECT status, attempt_count FROM delete_jobs WHERE id = :id")
                .param("id", jobId).query().listOfRows().stream().findFirst().orElse(null);
        int attempt;
        if (existing == null) {
            attempt = 1;
            jdbc.sql("""
                    INSERT INTO delete_jobs (id, entity_type, entity_id, entity_title, song_key, image_key, cover_image_key,
                                             video_key, full_video_key, status, current_stage, attempt_count, max_attempts,
                                             created_at, updated_at)
                    VALUES (:id, :type, :eid, :title, :song, :image, :cover, :video, :full, 'PENDING', 'QUEUED', 1, 3,
                            CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """)
                    .param("id", jobId).param("type", entity.get("entityType")).param("eid", entity.get("entityId"))
                    .param("title", entity.get("entityTitle")).param("song", entity.get("songKey"))
                    .param("image", entity.get("imageKey")).param("cover", entity.get("coverImageKey"))
                    .param("video", entity.get("videoKey")).param("full", entity.get("fullVideoKey"))
                    .update();
            counters.incrementDeleteJob();
        } else {
            attempt = (existing.get("attempt_count") == null ? 0 : ((Number) existing.get("attempt_count")).intValue()) + 1;
            jdbc.sql("""
                    UPDATE delete_jobs SET status = 'PENDING', current_stage = 'QUEUED', attempt_count = :a,
                           failure_reason = NULL, failed_at = NULL, updated_at = CURRENT_TIMESTAMP WHERE id = :id
                    """).param("a", attempt).param("id", jobId).update();
            counters.transitionDeleteJob((String) existing.get("status"), "PENDING");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("deleteJobId", jobId);
        for (String k : new String[] {"entityType", "entityId", "entityTitle", "songKey", "imageKey", "coverImageKey",
                "videoKey", "fullVideoKey"}) {
            payload.put(k, entity.get(k));
        }
        send("audio/delete.algolia", payload, "del-" + jobId + "-" + attempt);
        return jobId;
    }

    /** Koi bhi Inngest event (shorts/process, shorts/delete ...). */
    public boolean send(String name, Map<String, Object> data, String eventId) {
        try {
            inngest.send(name, data, eventId);
            log.info("Sent Inngest event {} ({})", name, eventId);
            return true;
        } catch (RuntimeException e) {
            log.error("Could not send Inngest event {} ({}): {}", name, eventId, e.getMessage());
            return false;
        }
    }
}
