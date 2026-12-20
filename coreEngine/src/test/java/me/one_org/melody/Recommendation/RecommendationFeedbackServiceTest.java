package me.one_org.melody.Recommendation;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Enums.StatusEnum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecommendationFeedbackServiceTest {

    @Mock
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("writeImpressions persists positions, surface, algorithmVersion, and recommId in a batch")
    void writeImpressionsBatchesRows() {
        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        SongDto s1 = SongDto.fromEntity(Song.builder().id("s1").title("One").status(StatusEnum.ACTIVE).build());
        SongDto s2 = SongDto.fromEntity(Song.builder().id("s2").title("Two").status(StatusEnum.ACTIVE).build());

        svc.writeImpressions("req-1", "u-1", "radio_queue", "mmr_v1", "rec-9", "seed-1", List.of(s1, s2), "mmr_hybrid");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object[]>> captor = ArgumentCaptor.forClass(List.class);
        verify(jdbc).batchUpdate(contains("INSERT INTO recommendation_impressions"), captor.capture());

        List<Object[]> rows = captor.getValue();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)[0]).isEqualTo("req-1");
        assertThat(rows.get(0)[2]).isEqualTo("radio_queue");
        assertThat(rows.get(0)[3]).isEqualTo("mmr_v1");
        assertThat(rows.get(0)[4]).isEqualTo("rec-9");
        assertThat(rows.get(0)[6]).isEqualTo("s1");
        assertThat(rows.get(0)[8]).isEqualTo((short) 0);
        assertThat(rows.get(1)[6]).isEqualTo("s2");
        assertThat(rows.get(1)[8]).isEqualTo((short) 1);
    }

    @Test
    @DisplayName("recordOutcome links outcome to impression_id when found")
    @SuppressWarnings("unchecked")
    void recordOutcomeLinksImpression() {
        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        when(jdbc.query(contains("SELECT id FROM recommendation_impressions"), any(ResultSetExtractor.class), eq("req-1"), eq("s1")))
                .thenReturn(42L);

        svc.recordOutcome("req-1", "u-1", "s1", "complete", 195_000, 200_000, 0.975, null, 0.9);

        verify(jdbc).update(contains("INSERT INTO recommendation_outcomes"),
                eq(42L), eq("req-1"), eq("u-1"), eq("s1"), eq("complete"),
                eq(195_000), eq(200_000), eq(0.975), eq(null), eq(0.9));
    }

    @Test
    @DisplayName("rollupDailyMetrics and pruneOldRecords execute cleanly and no-op without JdbcTemplate")
    void rollupAndPruneWork() {
        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        when(jdbc.update(contains("INSERT INTO recommendation_daily_metrics"), any(), any(), any())).thenReturn(3);
        when(jdbc.update(contains("DELETE FROM recommendation_outcomes"), eq(30))).thenReturn(10);
        when(jdbc.update(contains("DELETE FROM recommendation_impressions"), eq(30))).thenReturn(20);

        assertThat(svc.rollupDailyMetrics(LocalDate.of(2026, 12, 20))).isEqualTo(3);
        assertThat(svc.pruneOldRecords(30)).isEqualTo(30);

        RecommendationFeedbackService noDb = new RecommendationFeedbackService(null);
        assertThat(noDb.rollupDailyMetrics(LocalDate.now())).isZero();
        assertThat(noDb.pruneOldRecords(30)).isZero();
    }

    @Test
    @DisplayName("recordOutcome safely stores null impression_id when request is unlinked")
    @SuppressWarnings("unchecked")
    void recordOutcomeHandlesMissingImpression() {
        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        when(jdbc.query(contains("SELECT id FROM recommendation_impressions"), any(ResultSetExtractor.class), eq("req-missing"), eq("s9")))
                .thenReturn(null);

        svc.recordOutcome("req-missing", "u-1", "s9", "skip", 5_000, 200_000, 0.025, 5_000, -1.0);

        verify(jdbc).update(contains("INSERT INTO recommendation_outcomes"),
                eq(null), eq("req-missing"), eq("u-1"), eq("s9"), eq("skip"),
                eq(5_000), eq(200_000), eq(0.025), eq(5_000), eq(-1.0));
    }

    @Test
    @DisplayName("writeImpressions skips blank or null inputs gracefully")
    void writeImpressionsSkipsEmptyInputs() {
        RecommendationFeedbackService noDb = new RecommendationFeedbackService(null);
        noDb.recordImpressionsAsync("req-1", "u-1", "radio_queue", "mmr_v1", null, "seed-1", List.of(), "mmr_hybrid");
        noDb.recordOutcome("", "u-1", "s1", "play", 1000, 2000, 0.5, null, 0.6);

        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        svc.writeImpressions("req-empty", "u-1", "radio_queue", "mmr_v1", null, "seed-1", List.of(), "mmr_hybrid");
        verify(jdbc, org.mockito.Mockito.never()).batchUpdate(anyString(), any(List.class));
    }

    @Test
    @DisplayName("newRequestId generates unique IDs and DB failures are swallowed without throwing")
    @SuppressWarnings("unchecked")
    void handlesDbErrorsAndGeneratesUniqueRequestIds() {
        String id1 = RecommendationFeedbackService.newRequestId();
        String id2 = RecommendationFeedbackService.newRequestId();
        assertThat(id1).isNotBlank().isNotEqualTo(id2);

        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        when(jdbc.batchUpdate(contains("INSERT INTO recommendation_impressions"), any(List.class)))
                .thenThrow(new RuntimeException("DB down"));
        when(jdbc.query(contains("SELECT id FROM recommendation_impressions"), any(ResultSetExtractor.class), eq("req-err"), eq("s1")))
                .thenThrow(new RuntimeException("DB down"));

        SongDto s1 = SongDto.fromEntity(Song.builder().id("s1").title("One").status(StatusEnum.ACTIVE).build());
        svc.writeImpressions("req-err", "u-1", "radio_queue", "mmr_v1", null, "seed-1", List.of(s1), "mmr_hybrid");
        svc.recordOutcome("req-err", "u-1", "s1", "play", null, null, null, null, 0.3);
    }

    @Test
    @DisplayName("writeImpressionsWithSources persists per-item source tags (e.g. explore_bandit)")
    @SuppressWarnings("unchecked")
    void writeImpressionsWithSourcesTagsEachItem() {
        RecommendationFeedbackService svc = new RecommendationFeedbackService(jdbc);
        SongDto s1 = SongDto.fromEntity(Song.builder().id("s1").title("Exploit").status(StatusEnum.ACTIVE).build());
        SongDto s2 = SongDto.fromEntity(Song.builder().id("s2").title("Explore").status(StatusEnum.ACTIVE).build());

        svc.writeImpressionsWithSources("req-b", "u-1", "radio_queue", "mmr_bandit_v2", "rec-1", "seed-1",
                List.of(s1, s2), List.of("mmr_hybrid", "explore_bandit"), "mmr_hybrid");

        ArgumentCaptor<List<Object[]>> captor = ArgumentCaptor.forClass(List.class);
        verify(jdbc).batchUpdate(contains("INSERT INTO recommendation_impressions"), captor.capture());

        List<Object[]> rows = captor.getValue();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)[9]).isEqualTo("mmr_hybrid");
        assertThat(rows.get(1)[9]).isEqualTo("explore_bandit");
    }
}
