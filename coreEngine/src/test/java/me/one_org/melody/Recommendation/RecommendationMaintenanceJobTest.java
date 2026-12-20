package me.one_org.melody.Recommendation;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class RecommendationMaintenanceJobTest {

    @Test
    void runsDailyRollupForYesterdayAndTodayAndPrunesOldRows() {
        RecommendationFeedbackService feedback = mock(RecommendationFeedbackService.class);
        Clock fixed = Clock.fixed(Instant.parse("2026-12-21T02:15:00Z"), ZoneOffset.UTC);
        when(feedback.rollupDailyMetrics(LocalDate.of(2026, 12, 20))).thenReturn(2);
        when(feedback.rollupDailyMetrics(LocalDate.of(2026, 12, 21))).thenReturn(1);
        when(feedback.pruneOldRecords(30)).thenReturn(12);

        RecommendationMaintenanceJob job = new RecommendationMaintenanceJob(feedback, 30, fixed);
        job.runDaily();

        verify(feedback).rollupDailyMetrics(LocalDate.of(2026, 12, 20));
        verify(feedback).rollupDailyMetrics(LocalDate.of(2026, 12, 21));
        verify(feedback).pruneOldRecords(30);
    }
}
