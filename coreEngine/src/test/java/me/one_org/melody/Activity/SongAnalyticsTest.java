package me.one_org.melody.Activity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.ListenRange;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SeekMove;
import me.oneorg.melody.events.analytics.SongDayStats;
import me.oneorg.melody.events.analytics.SongQualityStats;
import me.oneorg.melody.events.analytics.SongSecondStats;

/** Unit test: song analytics ke pure calculations (pehle streams/ ka AnalyticsTopologyTest). */
class SongAnalyticsTest {

    private final Instant t0 = Instant.parse("2026-11-25T10:00:00Z");

    private static ListenRange r(long a, long b) {
        return ListenRange.newBuilder().setStartMs(a).setEndMs(b).build();
    }

    private PlayEvent play(List<ListenRange> ranges, Long exit, boolean skipped, List<SeekMove> seeks,
                           String quality, Long startup, int rebuffers) {
        return PlayEvent.newBuilder().setMeta(EventIds.meta(EventIds.newId(), t0, t0, "test"))
                .setUserId("u").setSongId("s1").setListenedRatio(0.5).setDurationMs(10_000L)
                .setRanges(ranges).setExitMs(exit).setSkipped(skipped).setSeeks(seeks)
                .setQuality(quality).setPlatform("ios").setStartupMs(startup).setRebufferCount(rebuffers)
                .setRebufferMs(rebuffers * 500L)
                .build();
    }

    @Test
    void secondsCoverWhatWasHeardExitsSkipsAndSeeks() {
        // 0-4 s suna, 4 s se 7 s pe seek, 7-9 s suna, 9 s pe skip; doosra play 2-5.5 s
        PlayEvent first = play(List.of(r(0, 4_000), r(7_000, 9_000)), 9_000L, true,
                List.of(SeekMove.newBuilder().setFromMs(4_000).setToMs(7_000).build()), "320kbps", 300L, 1);
        PlayEvent second = play(List.of(r(2_000, 5_500)), 5_500L, false, List.of(), "128kbps", 500L, 0);

        Map<Integer, SongSecondStats> t = new HashMap<>();
        for (PlayEvent p : List.of(first, second)) {
            SongAnalytics.secondDeltas(p).forEach((sec, x) -> t.merge(sec, x, SongAnalytics::sum));
        }
        assertThat(t.get(0).getListens()).isEqualTo(1);
        assertThat(t.get(2).getListens()).isEqualTo(2);
        assertThat(t.get(3).getListens()).isEqualTo(2);
        assertThat(t.get(5).getListens()).isEqualTo(1);
        assertThat(t.get(5).getExits()).isEqualTo(1);
        assertThat(t).doesNotContainKey(6);
        assertThat(t.get(4).getSeeksAway()).isEqualTo(1);
        assertThat(t.get(7).getSeeksInto()).isEqualTo(1);
        assertThat(t.get(8).getExits()).isEqualTo(1);
        assertThat(t.get(8).getSkips()).isEqualTo(1);
    }

    @Test
    void dailyTotalsUseRangesOrFallBackToRatioTimesDuration() {
        SongDayStats withRanges = SongAnalytics.playDay(play(List.of(r(0, 4_000), r(7_000, 9_000)), 9_000L, false, List.of(), "320kbps", 300L, 0));
        SongDayStats oldClient = SongAnalytics.playDay(play(List.of(), null, false, List.of(), null, null, 0));
        SongDayStats both = SongAnalytics.sum(withRanges, oldClient);
        assertThat(both.getDay()).isEqualTo(LocalDate.parse("2026-11-25"));
        assertThat(both.getPlays()).isEqualTo(2);
        assertThat(both.getListenedMs()).isEqualTo(6_000 + 5_000);
    }

    @Test
    void qualityIsGroupedAndStartupOnlyCountsWhenReported() {
        SongQualityStats a = SongAnalytics.qualityDelta(play(List.of(r(0, 1_000)), 1_000L, false, List.of(), "320kbps", 300L, 1));
        SongQualityStats b = SongAnalytics.qualityDelta(play(List.of(r(0, 1_000)), 1_000L, false, List.of(), "320kbps", 500L, 2));
        SongQualityStats high = SongAnalytics.sum(a, b);
        assertThat(high.getPlays()).isEqualTo(2);
        assertThat(high.getStartupMsSum()).isEqualTo(800);
        assertThat(high.getStartupSamples()).isEqualTo(2);
        assertThat(high.getRebufferCount()).isEqualTo(3);
        SongQualityStats unknown = SongAnalytics.qualityDelta(play(List.of(r(0, 1_000)), 1_000L, false, List.of(), null, null, 0));
        assertThat(unknown.getQuality()).isEqualTo("unknown");
        assertThat(unknown.getStartupSamples()).isZero();
    }

    @Test
    void aPlayCanNeverAddMoreThanAnHourOfSeconds() {
        PlayEvent huge = play(List.of(r(0, 10_000_000)), null, false, List.of(), null, null, 0);
        assertThat(SongAnalytics.secondDeltas(huge).values().stream().mapToLong(SongSecondStats::getListens).sum())
                .isEqualTo(3600);
    }
}
