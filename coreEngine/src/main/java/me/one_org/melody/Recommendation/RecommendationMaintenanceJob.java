package me.one_org.melody.Recommendation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Daily maintenance job for recommendation observability (Phase 3):
 * 1. Pre-aggregates yesterday + today into {@code recommendation_daily_metrics} (idempotent upsert).
 * 2. Prunes raw {@code recommendation_impressions} & {@code recommendation_outcomes} older than
 *    {@code retentionDays} (default 30); daily rollups stay forever.
 */
@Component
@Slf4j
public class RecommendationMaintenanceJob {

    private final RecommendationFeedbackService feedbackService;
    private final int retentionDays;
    private final Clock clock;

    @Autowired
    public RecommendationMaintenanceJob(
            RecommendationFeedbackService feedbackService,
            @Value("${melody.recommendations.retention-days:30}") int retentionDays) {
        this(feedbackService, retentionDays, Clock.systemUTC());
    }

    public RecommendationMaintenanceJob(
            RecommendationFeedbackService feedbackService,
            int retentionDays,
            Clock clock) {
        this.feedbackService = feedbackService;
        this.retentionDays = retentionDays > 0 ? retentionDays : 30;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Scheduled(cron = "${melody.recommendations.rollup-cron:0 15 2 * * *}", zone = "UTC")
    public void runDaily() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        LocalDate yesterday = today.minusDays(1);
        int yesterdayRows = feedbackService.rollupDailyMetrics(yesterday);
        int todayRows = feedbackService.rollupDailyMetrics(today);
        int pruned = feedbackService.pruneOldRecords(retentionDays);
        log.info("[REC-MAINT] Rolled up {} ({} rows) & {} ({} rows), pruned {} raw rows (> {}d)",
                yesterday, yesterdayRows, today, todayRows, pruned, retentionDays);
    }
}
