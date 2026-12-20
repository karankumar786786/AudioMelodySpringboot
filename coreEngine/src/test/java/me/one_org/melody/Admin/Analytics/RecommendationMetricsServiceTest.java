package me.one_org.melody.Admin.Analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import me.one_org.melody.Admin.Analytics.RecommendationMetricsService.ImpressionOutcome;
import me.one_org.melody.Recommendation.RecommendationExperiment;
import me.one_org.melody.Recommendation.RecommendationFeedbackService;

class RecommendationMetricsServiceTest {

    @Test
    void computesNdcgAt10AccuratelyAndIgnoresNegativeAndZeroGainRequests() {
        List<ImpressionOutcome> perfect = List.of(
                new ImpressionOutcome("r1", "radio_queue", "mmr_v1", 0, 1.0),
                new ImpressionOutcome("r1", "radio_queue", "mmr_v1", 1, 0.6),
                new ImpressionOutcome("r1", "radio_queue", "mmr_v1", 2, -1.0));
        assertThat(RecommendationMetricsService.computeMeanNdcgAt10(perfect)).isCloseTo(1.0, within(0.0001));

        List<ImpressionOutcome> inverted = List.of(
                new ImpressionOutcome("r2", "radio_queue", "mmr_v1", 0, -1.0),
                new ImpressionOutcome("r2", "radio_queue", "mmr_v1", 1, 1.0));
        double expectedInverted = (1.0 / (Math.log(3.0) / Math.log(2.0))) / 1.0;
        assertThat(RecommendationMetricsService.computeMeanNdcgAt10(inverted))
                .isCloseTo(expectedInverted, within(0.0001));

        List<ImpressionOutcome> allNegative = List.of(
                new ImpressionOutcome("r3", "radio_queue", "mmr_v1", 0, -1.0));
        assertThat(RecommendationMetricsService.computeMeanNdcgAt10(allNegative)).isEqualTo(0.0);
        assertThat(RecommendationMetricsService.computeMeanNdcgAt10(List.of())).isEqualTo(0.0);
    }

    @Test
    void refreshRollupTodayDelegatesToFeedbackService() {
        RecommendationFeedbackService feedback = mock(RecommendationFeedbackService.class);
        Clock fixed = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
        when(feedback.rollupDailyMetrics(LocalDate.of(2026, 12, 21))).thenReturn(4);

        RecommendationMetricsService svc = new RecommendationMetricsService(
                mock(JdbcClient.class), new RecommendationExperiment(50), feedback, fixed);

        Map<String, Object> out = svc.refreshRollupToday();
        assertThat(out).containsEntry("day", "2026-12-21").containsEntry("rowsUpdated", 4);
    }

    @Test
    void overviewHandlesEmptyDbGracefully() {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
        RecommendationMetricsService svc = new RecommendationMetricsService(
                mock(JdbcClient.class), new RecommendationExperiment(50), null, fixed);

        Map<String, Object> out = svc.overview("7d");
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) out.get("summary");
        assertThat(summary).containsEntry("impressions", 0L)
                .containsEntry("catalogCoveragePct", 0.0)
                .containsEntry("ndcgAt10", 0.0);
    }
}
