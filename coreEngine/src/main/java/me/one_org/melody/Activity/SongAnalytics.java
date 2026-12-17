package me.one_org.melody.Activity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import me.oneorg.melody.events.ListenRange;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SeekMove;
import me.oneorg.melody.events.analytics.SongDayStats;
import me.oneorg.melody.events.analytics.SongQualityStats;
import me.oneorg.melody.events.analytics.SongSecondStats;
import me.oneorg.melody.events.analytics.SongTimeline;

/**
 * Song analytics ke pure calculations (koi bahar ki call nahi) - pehle streams/ ka AnalyticsTopology.
 * Har play se: kaunse second sune / chhode / seek hue (heatmap), din ke totals, aur streaming quality.
 * Lake/HourlyAggregator (har ghante bucket se) inhe jod ke song_timeline / song_listen_daily / song_quality_daily me add karta hai.
 */
public final class SongAnalytics {

    /** Ek play ek ghante se zyada seconds nahi jod sakta, client kuch bhi bheje. */
    static final int MAX_SECONDS_PER_PLAY = 3600;
    static final double COMPLETION_RATIO = 0.9;

    private SongAnalytics() {}

    /** Instant -> UTC tareekh. */
    static LocalDate utcDay(Instant at) {
        return LocalDate.ofInstant(at, ZoneOffset.UTC);
    }

    // ---- Pure functions (koi bahar ki call nahi), unit tests se check -----------------------------

    /** Ek play ne jis jis second ko chhua, har second me uska hissa (second ke hisaab se). */
    public static Map<Integer, SongSecondStats> secondDeltas(PlayEvent e) {
        Map<Integer, long[]> acc = new LinkedHashMap<>(); // [listens, exits, skips, seek se gaye, seek se aaye]
        int budget = MAX_SECONDS_PER_PLAY;
        for (ListenRange r : e.getRanges()) {
            int from = (int) (r.getStartMs() / 1000);
            int to = (int) ((r.getEndMs() - 1) / 1000); // aakhri second jahan tak sach me pahuncha
            for (int sec = from; sec <= to && budget > 0; sec++, budget--) {
                acc.computeIfAbsent(sec, x -> new long[5])[0]++;
            }
        }
        Long exit = e.getExitMs();
        if (exit == null && !e.getRanges().isEmpty()) exit = e.getRanges().get(e.getRanges().size() - 1).getEndMs();
        if (exit != null && !e.getRanges().isEmpty()) {
            int sec = (int) (Math.max(0, exit - 1) / 1000);
            long[] v = acc.computeIfAbsent(sec, x -> new long[5]);
            v[1]++;
            if (e.getSkipped()) v[2]++;
        }
        for (SeekMove m : e.getSeeks()) {
            acc.computeIfAbsent((int) (m.getFromMs() / 1000), x -> new long[5])[3]++;
            acc.computeIfAbsent((int) (m.getToMs() / 1000), x -> new long[5])[4]++;
        }
        Map<Integer, SongSecondStats> out = new LinkedHashMap<>();
        acc.forEach((sec, v) -> out.put(sec, SongSecondStats.newBuilder()
                .setSongId(e.getSongId()).setSec(sec)
                .setListens(v[0]).setExits(v[1]).setSkips(v[2]).setSeeksAway(v[3]).setSeeksInto(v[4])
                .build()));
        return out;
    }

    /** Ek play ke per-second hisse ek record me, seconds order me. */
    public static SongTimeline timelineDelta(PlayEvent e) {
        List<SongSecondStats> secs = new ArrayList<>(secondDeltas(e).values());
        secs.sort(Comparator.comparingInt(SongSecondStats::getSec));
        return SongTimeline.newBuilder().setSongId(e.getSongId()).setSeconds(secs).build();
    }

    /** Asal me kitne milliseconds sune: ranges bheje hon to unse, warna ratio × duration. */
    public static long listenedMs(PlayEvent e) {
        if (!e.getRanges().isEmpty()) {
            return e.getRanges().stream().mapToLong(r -> r.getEndMs() - r.getStartMs()).sum();
        }
        long duration = e.getDurationMs() != null && e.getDurationMs() > 0 ? e.getDurationMs() : 180_000L;
        return Math.round(e.getListenedRatio() * duration);
    }

    /** Ek play ka din wala hissa: 1 play, stream hua?, poora suna?, kitne ms. */
    public static SongDayStats playDay(PlayEvent e) {
        LocalDate day = utcDay(e.getMeta().getOccurredAt());
        return SongDayStats.newBuilder()
                .setSongId(e.getSongId()).setDay(day)
                .setPlays(1)
                .setQualifiedStreams(QualifiedStream.qualifies(e.getListenedRatio(), e.getDurationMs()) ? 1 : 0)
                .setCompletions(e.getListenedRatio() >= COMPLETION_RATIO ? 1 : 0)
                .setListenedMs(listenedMs(e))
                .build();
    }

    /** Ek play ka quality wala hissa: quality, platform, startup time, buffering. */
    public static SongQualityStats qualityDelta(PlayEvent e) {
        LocalDate day = utcDay(e.getMeta().getOccurredAt());
        return SongQualityStats.newBuilder()
                .setSongId(e.getSongId()).setDay(day)
                .setQuality(e.getQuality() == null ? "unknown" : e.getQuality())
                .setPlatform(e.getPlatform() == null ? "unknown" : e.getPlatform())
                .setPlays(1)
                .setListenedMs(listenedMs(e))
                .setStartupMsSum(e.getStartupMs() == null ? 0 : e.getStartupMs())
                .setStartupSamples(e.getStartupMs() == null ? 0 : 1)
                .setRebufferCount(e.getRebufferCount())
                .setRebufferMs(e.getRebufferMs())
                .build();
    }

    /** Do second-stats ko jodo. */
    static SongSecondStats sum(SongSecondStats a, SongSecondStats b) {
        return SongSecondStats.newBuilder(a)
                .setListens(a.getListens() + b.getListens())
                .setExits(a.getExits() + b.getExits())
                .setSkips(a.getSkips() + b.getSkips())
                .setSeeksAway(a.getSeeksAway() + b.getSeeksAway())
                .setSeeksInto(a.getSeeksInto() + b.getSeeksInto())
                .build();
    }

    /** Do day-stats ko jodo. */
    static SongDayStats sum(SongDayStats a, SongDayStats b) {
        return SongDayStats.newBuilder(a)
                .setPlays(a.getPlays() + b.getPlays())
                .setQualifiedStreams(a.getQualifiedStreams() + b.getQualifiedStreams())
                .setCompletions(a.getCompletions() + b.getCompletions())
                .setSkips(a.getSkips() + b.getSkips())
                .setListenedMs(a.getListenedMs() + b.getListenedMs())
                .build();
    }

    /** Do quality-stats ko jodo. */
    static SongQualityStats sum(SongQualityStats a, SongQualityStats b) {
        return SongQualityStats.newBuilder(a)
                .setPlays(a.getPlays() + b.getPlays())
                .setListenedMs(a.getListenedMs() + b.getListenedMs())
                .setStartupMsSum(a.getStartupMsSum() + b.getStartupMsSum())
                .setStartupSamples(a.getStartupSamples() + b.getStartupSamples())
                .setRebufferCount(a.getRebufferCount() + b.getRebufferCount())
                .setRebufferMs(a.getRebufferMs() + b.getRebufferMs())
                .build();
    }
}
