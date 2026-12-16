package me.one_org.melody.Admin.Common;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Unit test: job progress DTO Django ke to_job_progress_dto jaisa (stages, status, durations). */
class JobProgressTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 20, 10, 0, 0);

    private static Timestamp at(int seconds) {
        return Timestamp.valueOf(T0.plusSeconds(seconds));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> stage(Map<String, Object> dto, String name) {
        return ((List<Map<String, Object>>) dto.get("stages")).stream()
                .filter(s -> name.equals(s.get("stageName"))).findFirst().orElseThrow();
    }

    @Test
    void completedJobHasAllStagesDoneAndTotalTime() {
        Map<String, Object> job = new HashMap<>();
        job.put("id", "j1");
        job.put("status", "COMPLETED");
        job.put("current_stage", "COMPLETED");
        job.put("created_at", at(0));
        job.put("transcoding_started_at", at(5));
        job.put("transcoded_at", at(65));
        job.put("recommendation_saved_at", at(70));
        job.put("search_saved_at", at(72));
        job.put("completed_at", at(75));
        job.put("saved_in_recommendation", true);
        job.put("saved_in_search", true);

        Map<String, Object> dto = JobProgress.toDto(job, T0.plusSeconds(500));
        assertThat(dto.get("elapsedTotalMs")).isEqualTo(75_000L);
        assertThat(dto.get("currentStageElapsedMs")).isNull();
        assertThat(stage(dto, "QUEUED").get("durationMs")).isEqualTo(5_000L);
        for (String s : List.of("QUEUED", "TRANSCODING", "RECOMMENDATION_INDEXING", "SEARCH_INDEXING", "FINALIZING")) {
            assertThat(stage(dto, s).get("status")).as(s).isEqualTo("COMPLETED");
        }
        assertThat(stage(dto, "FINALIZING").get("label")).isEqualTo("Finalize & Publish");
        assertThat(dto.get("createdAt")).isEqualTo("2026-11-20T10:00");
    }

    @Test
    void failedAtRecommendationMarksThatStageAndLeavesTheRestPending() {
        Map<String, Object> job = new HashMap<>();
        job.put("id", "j2");
        job.put("status", "FAILED");
        job.put("current_stage", "RECOMMENDATION_INDEXING");
        job.put("created_at", at(0));
        job.put("transcoding_started_at", at(2));
        job.put("transcoded_at", at(30));
        job.put("failed_at", at(40));

        Map<String, Object> dto = JobProgress.toDto(job, T0.plusSeconds(500));
        assertThat(stage(dto, "TRANSCODING").get("status")).isEqualTo("COMPLETED");
        assertThat(stage(dto, "RECOMMENDATION_INDEXING").get("status")).isEqualTo("FAILED");
        assertThat(stage(dto, "RECOMMENDATION_INDEXING").get("durationMs")).isEqualTo(10_000L);
        assertThat(stage(dto, "SEARCH_INDEXING").get("status")).isEqualTo("PENDING");
        assertThat(stage(dto, "FINALIZING").get("status")).isEqualTo("FAILED");
        assertThat(dto.get("elapsedTotalMs")).isEqualTo(40_000L);
    }

    @Test
    void reprocessSkipsIndexingAndRunningJobsShowStageTime() {
        Map<String, Object> job = new HashMap<>();
        job.put("id", "j3");
        job.put("status", "PROCESSING");
        job.put("current_stage", "TRANSCODING");
        job.put("is_audio_reprocess", true);
        job.put("created_at", at(0));
        job.put("transcoding_started_at", at(10));

        Map<String, Object> dto = JobProgress.toDto(job, T0.plusSeconds(70));
        assertThat(stage(dto, "TRANSCODING").get("status")).isEqualTo("IN_PROGRESS");
        assertThat(stage(dto, "TRANSCODING").get("durationMs")).isEqualTo(60_000L);
        assertThat(stage(dto, "RECOMMENDATION_INDEXING").get("status")).isEqualTo("SKIPPED");
        assertThat(stage(dto, "SEARCH_INDEXING").get("status")).isEqualTo("SKIPPED");
        assertThat(stage(dto, "FINALIZING").get("label")).isEqualTo("Update Song Record");
        assertThat(dto.get("currentStageElapsedMs")).isEqualTo(60_000L);
        assertThat(dto.get("elapsedTotalMs")).isEqualTo(70_000L);
    }
}
