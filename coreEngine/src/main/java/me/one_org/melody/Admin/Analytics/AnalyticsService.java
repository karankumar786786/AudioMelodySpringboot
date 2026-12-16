package me.one_org.melody.Admin.Analytics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.AdminJson;

/**
 * Listening analytics (Django catalog/analytics_views.py). Numbers V19 tables se aate hain jinhe ActivityConsumer
 * bharta hai (song_listen_daily, song_quality_daily, song_timeline); events na hon to plays / completion user_history se.
 * Data lake hata diya gaya hai, isliye lake wale hisse (audience, kab suna, platforms, cohorts) "available: false".
 */
@Service
public class AnalyticsService {

    static final Map<String, Integer> RANGES = Map.of("7d", 7, "30d", 30, "90d", 90);
    static final int COMPLETION_PART = 90;
    static final int HOOK_WINDOW_SEC = 10;
    static final double MS_PER_HOUR = 3_600_000d;
    static final String LAKE_GONE = "The data lake was removed; this view uses Postgres only";

    private final JdbcClient jdbc;
    /** "Aaj" kaunsa din hai - UTC (daily tables bhi UTC din se likhi jaati hain, SongAnalytics.utcDay). Test fixed clock deta hai. */
    private final Clock clock;

    @Autowired
    public AnalyticsService(JdbcClient jdbc) {
        this(jdbc, Clock.systemUTC());
    }

    AnalyticsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** label, start (null = all), end, prevStart, prevEnd. */
    record Range(String label, LocalDate start, LocalDate end, LocalDate prevStart, LocalDate prevEnd) {
        static Range parse(String value, LocalDate today) {
            String label = value != null && (RANGES.containsKey(value) || value.equals("all")) ? value : "30d";
            if (label.equals("all")) return new Range(label, null, today, null, null);
            int days = RANGES.get(label);
            LocalDate start = today.minusDays(days - 1L);
            LocalDate prevEnd = start.minusDays(1);
            return new Range(label, start, today, prevEnd.minusDays(days - 1L), prevEnd);
        }

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", label);
            m.put("start", start == null ? null : start.toString());
            m.put("end", end.toString());
            return m;
        }
    }

    public Map<String, Object> song(String songId, String rangeRaw) {
        Map<String, Object> s = jdbc.sql("SELECT s.*, m.total_streams FROM songs s LEFT JOIN song_metadata m ON m.song_id = s.id WHERE s.id = :id")
                .param("id", songId).query().listOfRows().stream().findFirst().orElseThrow(AdminApiException::notFound);
        Range r = Range.parse(rangeRaw, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
        int duration = s.get("duration") == null ? 0 : ((Number) s.get("duration")).intValue();

        Map<String, Object> song = new LinkedHashMap<>();
        song.put("id", s.get("id"));
        song.put("title", s.get("title"));
        song.put("artistName", s.get("artist_name"));
        song.put("duration", duration);
        song.put("songKey", s.get("song_key"));
        song.put("imageKey", s.get("image_key"));
        song.put("status", s.get("status"));
        song.put("totalStreams", n(s.get("total_streams")));
        song.put("createdAt", AdminJson.iso(s.get("created_at")));

        Map<String, Object> lake = new LinkedHashMap<>();
        lake.put("available", false);
        lake.put("error", LAKE_GONE);
        lake.put("audience", null);
        lake.put("whenListened", List.of());
        lake.put("platforms", List.of());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("song", song);
        out.put("range", r.json());
        out.put("kpis", kpis(songId, r));
        out.put("engagement", engagement(songId));
        out.put("daily", daily(songId, r.start(), r.end()));
        out.put("timeline", timeline(songId, duration));
        out.put("quality", quality(songId, r.start(), r.end()));
        out.put("lake", lake);
        return out;
    }

    public Map<String, Object> overview(String rangeRaw) {
        Range r = Range.parse(rangeRaw, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
        Filter f = filter("day", r.start(), r.end(), null);
        List<Map<String, Object>> top = jdbc.sql("""
                SELECT song_id, sum(plays) AS p, sum(completions) AS c, sum(skips) AS s, sum(listened_ms) AS ms
                  FROM song_listen_daily WHERE 1=1""" + f.sql + " GROUP BY song_id ORDER BY p DESC LIMIT 10")
                .params(f.params).query().listOfRows();
        List<Map<String, Object>> topCompletion = jdbc.sql("""
                SELECT song_id, sum(plays) AS p, sum(completions) AS c FROM song_listen_daily WHERE 1=1""" + f.sql
                        + " GROUP BY song_id HAVING sum(plays) >= 20 ORDER BY sum(completions) * 1.0 / sum(plays) DESC LIMIT 10")
                .params(f.params).query().listOfRows();
        if (top.isEmpty()) {
            Filter h = filter("listened_at", r.start(), r.end(), null);
            top = new ArrayList<>();
            for (Map<String, Object> row : jdbc.sql("SELECT song_id, count(*) AS p, sum(CASE WHEN part >= " + COMPLETION_PART
                    + " THEN 1 ELSE 0 END) AS c FROM user_history WHERE 1=1" + h.sql + " GROUP BY song_id ORDER BY p DESC LIMIT 10")
                    .params(h.params).query().listOfRows()) {
                Map<String, Object> m = new HashMap<>(row);
                m.put("s", null);
                m.put("ms", null);
                top.add(m);
            }
        }
        Set<String> ids = new HashSet<>();
        top.forEach(x -> ids.add((String) x.get("song_id")));
        topCompletion.forEach(x -> ids.add((String) x.get("song_id")));
        Map<String, Map<String, Object>> titles = titles(ids);

        List<Map<String, Object>> topSongs = new ArrayList<>();
        for (Map<String, Object> x : top) {
            Map<String, Object> m = withTitle((String) x.get("song_id"), titles);
            long p = n(x.get("p"));
            m.put("plays", p);
            m.put("completionRate", ratio(n(x.get("c")), p));
            m.put("skipRate", x.get("s") == null ? null : ratio(n(x.get("s")), p));
            m.put("listenedHours", x.get("ms") == null ? null : round(n(x.get("ms")) / MS_PER_HOUR, 2));
            topSongs.add(m);
        }
        List<Map<String, Object>> topComp = new ArrayList<>();
        for (Map<String, Object> x : topCompletion) {
            Map<String, Object> m = withTitle((String) x.get("song_id"), titles);
            long p = n(x.get("p"));
            m.put("plays", p);
            m.put("completionRate", ratio(n(x.get("c")), p));
            topComp.add(m);
        }

        // Quality mix: har quality ka plays-weighted startup aur rebuffers
        Map<Object, double[]> mix = new LinkedHashMap<>();   // plays, startupSum, startupPlays, rbSum
        for (Map<String, Object> q : quality(null, r.start(), r.end())) {
            double[] a = mix.computeIfAbsent(q.get("quality"), k -> new double[4]);
            long plays = (long) q.get("plays");
            a[0] += plays;
            if (q.get("avgStartupMs") != null) {
                a[1] += ((Number) q.get("avgStartupMs")).doubleValue() * plays;
                a[2] += plays;
            }
            a[3] += ((Number) q.get("rebuffersPerPlay")).doubleValue() * plays;
        }
        List<Map<String, Object>> qualityMix = new ArrayList<>();
        mix.forEach((quality, a) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("quality", quality);
            m.put("plays", (long) a[0]);
            m.put("avgStartupMs", a[2] > 0 ? Math.round(a[1] / a[2]) : null);
            m.put("rebuffersPerPlay", a[0] > 0 ? round(a[3] / a[0], 4) : 0);
            qualityMix.add(m);
        });
        qualityMix.sort(Comparator.comparingLong(m -> -((long) m.get("plays"))));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("range", r.json());
        out.put("kpis", kpis(null, r));
        out.put("daily", daily(null, r.start(), r.end()));
        out.put("topSongs", topSongs);
        out.put("topCompletion", topComp);
        out.put("skippedIntros", List.of());
        out.put("qualityMix", qualityMix);
        out.put("retention", List.of());
        out.put("lake", Map.of("available", false, "error", LAKE_GONE));
        return out;
    }

    // ---- KPIs ----

    Map<String, Object> kpis(String songId, Range r) {
        Map<String, Object> current = period(songId, r.start(), r.end());
        Map<String, Object> previous = r.start() == null ? null : period(songId, r.prevStart(), r.prevEnd());
        Map<String, Object> change = new LinkedHashMap<>();
        for (String k : List.of("plays", "listeners", "qualifiedStreams", "completions", "completionRate", "skips", "listenedHours")) {
            change.put(k, change(num(current.get(k)), previous == null ? null : num(previous.get(k))));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("current", current);
        out.put("previous", previous);
        out.put("change", change);
        return out;
    }

    private Map<String, Object> period(String songId, LocalDate start, LocalDate end) {
        Filter f = filter("day", start, end, songId);
        Map<String, Object> agg = jdbc.sql("""
                SELECT coalesce(sum(plays), 0) AS plays, coalesce(sum(qualified_streams), 0) AS q,
                       coalesce(sum(completions), 0) AS c, coalesce(sum(skips), 0) AS s, coalesce(sum(listened_ms), 0) AS ms
                  FROM song_listen_daily WHERE 1=1""" + f.sql).params(f.params).query().singleRow();
        Filter h = filter("listened_at", start, end, songId);
        Map<String, Object> hist = jdbc.sql("SELECT count(*) AS plays, count(DISTINCT user_id) AS listeners, "
                + "coalesce(sum(CASE WHEN part >= " + COMPLETION_PART + " THEN 1 ELSE 0 END), 0) AS c, avg(part) AS avg_part "
                + "FROM user_history WHERE 1=1" + h.sql).params(h.params).query().singleRow();

        boolean fromEvents = n(agg.get("plays")) > 0;
        long plays = fromEvents ? n(agg.get("plays")) : n(hist.get("plays"));
        long completions = fromEvents ? n(agg.get("c")) : n(hist.get("c"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", fromEvents ? "events" : "history");
        m.put("plays", plays);
        m.put("listeners", n(hist.get("listeners")));
        m.put("qualifiedStreams", n(agg.get("q")));
        m.put("completions", completions);
        m.put("completionRate", ratio(completions, plays));
        m.put("skips", n(agg.get("s")));
        m.put("skipRate", fromEvents ? ratio(n(agg.get("s")), plays) : null);
        m.put("avgListened", hist.get("avg_part") == null ? 0.0 : round(((Number) hist.get("avg_part")).doubleValue() / 100, 4));
        m.put("listenedHours", round(n(agg.get("ms")) / MS_PER_HOUR, 2));
        return m;
    }

    List<Map<String, Object>> daily(String songId, LocalDate start, LocalDate end) {
        Filter f = filter("day", start, end, songId);
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT day, sum(plays) AS p, sum(qualified_streams) AS q, sum(completions) AS c, sum(skips) AS s,
                       sum(listened_ms) AS ms FROM song_listen_daily WHERE 1=1""" + f.sql + " GROUP BY day ORDER BY day")
                .params(f.params).query().listOfRows();
        List<Map<String, Object>> out = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (Map<String, Object> r : rows) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("day", String.valueOf(r.get("day")).substring(0, 10));
                m.put("plays", n(r.get("p")));
                m.put("qualifiedStreams", n(r.get("q")));
                m.put("completions", n(r.get("c")));
                m.put("skips", n(r.get("s")));
                m.put("listenedHours", round(n(r.get("ms")) / MS_PER_HOUR, 3));
                out.add(m);
            }
            return out;
        }
        Filter h = filter("listened_at", start, end, songId);
        for (Map<String, Object> r : jdbc.sql("SELECT CAST(listened_at AS DATE) AS d, count(*) AS p, count(DISTINCT user_id) AS u, "
                + "sum(CASE WHEN part >= " + COMPLETION_PART + " THEN 1 ELSE 0 END) AS c FROM user_history WHERE 1=1" + h.sql
                + " GROUP BY CAST(listened_at AS DATE) ORDER BY d").params(h.params).query().listOfRows()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("day", String.valueOf(r.get("d")).substring(0, 10));
            m.put("plays", n(r.get("p")));
            m.put("listeners", n(r.get("u")));
            m.put("completions", n(r.get("c")));
            m.put("skips", null);
            out.add(m);
        }
        return out;
    }

    // ---- Timeline ----

    Map<String, Object> timeline(String songId, int durationSec) {
        List<long[]> rows = jdbc.sql("SELECT sec, listens, exits, skips, seeks_away, seeks_into FROM song_timeline WHERE song_id = :id ORDER BY sec")
                .param("id", songId).query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                        rs.getLong(5), rs.getLong(6)}).list();
        if (rows.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("seconds", List.of());
            empty.put("hooks", List.of());
            empty.put("summary", null);
            return empty;
        }
        return buildTimeline(rows, durationSec);
    }

    /** Har second ki series + retention + replay "hooks" (Django build_timeline jaisa). */
    static Map<String, Object> buildTimeline(List<long[]> rows, int durationSec) {
        Map<Integer, long[]> bySec = new HashMap<>();
        int last = durationSec - 1;
        for (long[] r : rows) {
            bySec.put((int) r[0], r);
            last = Math.max(last, (int) r[0]);
        }
        List<Map<String, Object>> seconds = new ArrayList<>();
        for (int s = 0; s <= last; s++) {
            long[] r = bySec.get(s);
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("sec", s);
            x.put("listens", r == null ? 0L : r[1]);
            x.put("exits", r == null ? 0L : r[2]);
            x.put("skips", r == null ? 0L : r[3]);
            x.put("seeksAway", r == null ? 0L : r[4]);
            x.put("seeksInto", r == null ? 0L : r[5]);
            seconds.add(x);
        }
        long starts = seconds.isEmpty() ? 0 : (long) seconds.get(0).get("listens");
        long base = starts;
        if (base == 0) for (Map<String, Object> x : seconds) base = Math.max(base, (long) x.get("listens"));
        for (Map<String, Object> x : seconds) x.put("retention", ratio((long) x.get("listens"), base));

        long[] replay = new long[seconds.size()];
        Long runningMin = null;
        for (int i = 0; i < seconds.size(); i++) {
            long l = (long) seconds.get(i).get("listens");
            runningMin = runningMin == null ? l : Math.min(runningMin, l);
            replay[i] = Math.max(0, l - runningMin) + (long) seconds.get(i).get("seeksInto");
        }
        // 10 second ki khidkiyan, score se bade pehle (barabar ho to baad wali pehle, Python sorted(reverse) jaisa)
        List<long[]> candidates = new ArrayList<>();
        for (int i = 0; i <= seconds.size() - HOOK_WINDOW_SEC; i++) {
            long score = 0;
            for (int j = i; j < i + HOOK_WINDOW_SEC; j++) score += replay[j];
            candidates.add(new long[] {score, i});
        }
        candidates.sort((a, b) -> a[0] != b[0] ? Long.compare(b[0], a[0]) : Long.compare(b[1], a[1]));
        boolean[] used = new boolean[seconds.size()];
        List<Map<String, Object>> hooks = new ArrayList<>();
        for (long[] c : candidates) {
            if (c[0] <= 0 || hooks.size() >= 3) break;
            int i = (int) c[1];
            boolean overlap = false;
            for (int j = i; j < i + HOOK_WINDOW_SEC; j++) overlap |= used[j];
            if (overlap) continue;
            for (int j = i; j < i + HOOK_WINDOW_SEC; j++) used[j] = true;
            Map<String, Object> h = new LinkedHashMap<>();
            h.put("startSec", i);
            h.put("endSec", i + HOOK_WINDOW_SEC);
            h.put("score", c[0]);
            hooks.add(h);
        }
        hooks.sort(Comparator.comparingInt(h -> (int) h.get("startSec")));

        long totalExits = 0, earlyExits = 0, totalSkips = 0, totalSeeks = 0;
        Map<String, Object> peak = null;
        for (int i = 0; i < seconds.size(); i++) {
            Map<String, Object> x = seconds.get(i);
            totalExits += (long) x.get("exits");
            if (i < 30) earlyExits += (long) x.get("exits");
            totalSkips += (long) x.get("skips");
            totalSeeks += (long) x.get("seeksAway");
            if (peak == null || (long) x.get("listens") > (long) peak.get("listens")) peak = x;
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("trackedPlays", starts);
        summary.put("peakSec", peak != null && (long) peak.get("listens") > 0 ? peak.get("sec") : null);
        summary.put("earlyExitRate", ratio(earlyExits, totalExits));
        summary.put("totalSkips", totalSkips);
        summary.put("totalSeeks", totalSeeks);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seconds", seconds);
        out.put("hooks", hooks);
        out.put("summary", summary);
        return out;
    }

    // ---- Quality / engagement ----

    List<Map<String, Object>> quality(String songId, LocalDate start, LocalDate end) {
        Filter f = filter("day", start, end, songId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : jdbc.sql("""
                SELECT quality, platform, sum(plays) AS p, sum(listened_ms) AS ms, sum(startup_ms_sum) AS st,
                       sum(startup_samples) AS sn, sum(rebuffer_count) AS rb, sum(rebuffer_ms) AS rbms
                  FROM song_quality_daily WHERE 1=1""" + f.sql + " GROUP BY quality, platform ORDER BY sum(plays) DESC")
                .params(f.params).query().listOfRows()) {
            long plays = n(r.get("p"));
            long listened = n(r.get("ms"));
            long sn = n(r.get("sn"));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("quality", r.get("quality"));
            m.put("platform", r.get("platform"));
            m.put("plays", plays);
            m.put("listenedHours", round(listened / MS_PER_HOUR, 2));
            m.put("avgStartupMs", sn > 0 ? Math.round((double) n(r.get("st")) / sn) : null);
            m.put("rebuffersPerPlay", ratio(n(r.get("rb")), plays));
            m.put("rebufferMsPerPlay", plays > 0 ? Math.round((double) n(r.get("rbms")) / plays) : 0);
            m.put("stallRatio", ratio(n(r.get("rbms")), listened + n(r.get("rbms"))));
            out.add(m);
        }
        return out;
    }

    private Map<String, Object> engagement(String songId) {
        Map<String, Object> c = jdbc.sql("""
                SELECT (SELECT count(*) FROM user_favourite_songs WHERE song_id = :id) AS fav,
                       (SELECT count(*) FROM user_playlist_songs WHERE song_id = :id) AS pl,
                       (SELECT count(*) FROM shorts WHERE song_id = :id AND status = 'READY') AS sh
                """).param("id", songId).query().singleRow();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("favourites", n(c.get("fav")));
        m.put("playlistAdds", n(c.get("pl")));
        m.put("shorts", n(c.get("sh")));
        return m;
    }

    private Map<String, Map<String, Object>> titles(Set<String> ids) {
        Map<String, Map<String, Object>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        for (Map<String, Object> r : jdbc.sql("SELECT id, title, artist_name, image_key FROM songs WHERE id IN (:ids)")
                .param("ids", new ArrayList<>(ids)).query().listOfRows()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", r.get("title"));
            m.put("artistName", r.get("artist_name"));
            m.put("imageKey", r.get("image_key"));
            out.put((String) r.get("id"), m);
        }
        return out;
    }

    private static Map<String, Object> withTitle(String id, Map<String, Map<String, Object>> titles) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("songId", id);
        Map<String, Object> t = titles.get(id);
        m.put("title", t == null ? null : t.get("title"));
        m.put("artistName", t == null ? null : t.get("artistName"));
        m.put("imageKey", t == null ? null : t.get("imageKey"));
        return m;
    }

    // ---- helpers ----

    record Filter(String sql, Map<String, Object> params) {}

    /** " AND col >= start AND col < end+1" (+ song). */
    static Filter filter(String column, LocalDate start, LocalDate end, String songId) {
        StringBuilder sql = new StringBuilder();
        Map<String, Object> p = new LinkedHashMap<>();
        if (start != null) {
            sql.append(" AND ").append(column).append(" >= :fromDay");
            p.put("fromDay", start.atStartOfDay());
        }
        if (end != null) {
            sql.append(" AND ").append(column).append(" < :toDay");
            p.put("toDay", end.plusDays(1).atStartOfDay());
        }
        if (songId != null) {
            sql.append(" AND song_id = :songId");
            p.put("songId", songId);
        }
        return new Filter(sql.toString(), p);
    }

    static Double change(double current, Double previous) {
        if (previous == null) return null;
        if (previous == 0) return current == 0 ? null : 1.0;
        return round((current - previous) / previous, 4);
    }

    static double ratio(long a, long b) {
        return b == 0 ? 0.0 : round((double) a / b, 4);
    }

    /** Python round() (banker's rounding) jaisa. */
    static double round(double v, int places) {
        return BigDecimal.valueOf(v).setScale(places, RoundingMode.HALF_EVEN).doubleValue();
    }

    private static long n(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }

    private static double num(Object o) {
        return o == null ? 0.0 : ((Number) o).doubleValue();
    }
}
