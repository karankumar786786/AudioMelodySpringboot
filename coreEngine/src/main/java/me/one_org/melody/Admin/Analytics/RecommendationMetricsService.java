package me.one_org.melody.Admin.Analytics;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Recommendation.RecommendationExperiment;
import me.one_org.melody.Recommendation.RecommendationFeedbackService;

/**
 * Admin evaluation metrics for recommendations (Phase 3):
 * Reads {@code recommendation_daily_metrics} + catalog active count + raw outcomes (for NDCG@10)
 * and compares {@code mmr_v1} vs {@code mmr_bandit_v2} and {@code explore_bandit} vs exploit sources.
 */
@Service
public class RecommendationMetricsService {

    private final JdbcClient jdbc;
    private final RecommendationExperiment experiment;
    private final RecommendationFeedbackService feedbackService;
    private final Clock clock;

    @Autowired
    public RecommendationMetricsService(
            JdbcClient jdbc,
            @Autowired(required = false) RecommendationExperiment experiment,
            @Autowired(required = false) RecommendationFeedbackService feedbackService) {
        this(jdbc, experiment, feedbackService, Clock.systemUTC());
    }

    public RecommendationMetricsService(
            JdbcClient jdbc,
            RecommendationExperiment experiment,
            RecommendationFeedbackService feedbackService,
            Clock clock) {
        this.jdbc = jdbc;
        this.experiment = experiment;
        this.feedbackService = feedbackService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Raw row for NDCG@10 computation across impressions within one request. */
    public record ImpressionOutcome(String requestId, String surface, String algorithmVersion, int position, double reward) {}

    public Map<String, Object> overview(String rangeRaw) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        AnalyticsService.Range range = AnalyticsService.Range.parse(rangeRaw, today);

        List<Map<String, Object>> metricRows = fetchDailyMetricRows(range.start(), range.end());
        long activeSongs = countActiveSongs();
        long uniqueItemsShown = countUniqueItemsShown(range.start(), range.end());
        List<ImpressionOutcome> ndcgRows = fetchImpressionOutcomes(range.start(), range.end());

        double overallNdcg = computeMeanNdcgAt10(ndcgRows);
        Map<String, Double> ndcgByVariant = computeNdcgByVariant(ndcgRows);

        long impressions = 0, plays = 0, qualified = 0, completions = 0;
        long fastSkips = 0, likes = 0, dislikes = 0, shares = 0;
        double rewardSum = 0.0;

        Map<String, double[]> variantAgg = new LinkedHashMap<>();
        Map<String, double[]> sourceAgg = new LinkedHashMap<>();
        Map<String, double[]> dailyAgg = new LinkedHashMap<>();

        for (Map<String, Object> r : metricRows) {
            String day = String.valueOf(r.get("day"));
            String surface = str(r.get("surface"));
            String algo = str(r.get("algorithm_version"));
            String source = str(r.get("source"));

            long imp = lng(r.get("impressions"));
            long pl = lng(r.get("plays"));
            long q = lng(r.get("qualified_streams"));
            long comp = lng(r.get("completions"));
            long fs = lng(r.get("fast_skips_10s"));
            long lk = lng(r.get("likes"));
            long dl = lng(r.get("dislikes"));
            long sh = lng(r.get("shares"));
            double rw = dbl(r.get("reward_sum"));

            impressions += imp; plays += pl; qualified += q; completions += comp;
            fastSkips += fs; likes += lk; dislikes += dl; shares += sh; rewardSum += rw;

            accumulate(variantAgg, surface + "|" + algo, imp, pl, q, comp, fs, lk, dl, sh, rw);
            accumulate(sourceAgg, source, imp, pl, q, comp, fs, lk, dl, sh, rw);
            accumulate(dailyAgg, day, imp, pl, q, comp, fs, lk, dl, sh, rw);
        }

        List<Map<String, Object>> byVariant = new ArrayList<>();
        for (Map.Entry<String, double[]> e : variantAgg.entrySet()) {
            String[] parts = e.getKey().split("\\|", 2);
            Map<String, Object> row = formatBucket(e.getValue());
            row.put("surface", parts[0]);
            row.put("algorithmVersion", parts.length > 1 ? parts[1] : "");
            row.put("ndcgAt10", round4(ndcgByVariant.getOrDefault(e.getKey(), 0.0)));
            byVariant.add(row);
        }

        List<Map<String, Object>> bySource = new ArrayList<>();
        double explorationWinRate = 0.0;
        double exploitWinRate = 0.0;
        long exploitImpressions = 0;
        double exploitQualified = 0.0;
        for (Map.Entry<String, double[]> e : sourceAgg.entrySet()) {
            Map<String, Object> row = formatBucket(e.getValue());
            row.put("source", e.getKey());
            bySource.add(row);
            if (RecommendationExperiment.SOURCE_BANDIT.equals(e.getKey())) {
                explorationWinRate = safeRate(e.getValue()[2], e.getValue()[0]);
            } else {
                exploitImpressions += (long) e.getValue()[0];
                exploitQualified += e.getValue()[2];
            }
        }
        exploitWinRate = safeRate(exploitQualified, exploitImpressions);

        List<Map<String, Object>> daily = new ArrayList<>();
        dailyAgg.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> {
                    Map<String, Object> row = formatBucket(e.getValue());
                    row.put("day", e.getKey());
                    daily.add(row);
                });

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("impressions", impressions);
        summary.put("plays", plays);
        summary.put("qualifiedStreams", qualified);
        summary.put("completions", completions);
        summary.put("fastSkips10s", fastSkips);
        summary.put("likes", likes);
        summary.put("dislikes", dislikes);
        summary.put("shares", shares);
        summary.put("rewardSum", round2(rewardSum));
        summary.put("fastSkipRate", safeRate(fastSkips, plays));
        summary.put("qualifiedStreamRate", safeRate(qualified, impressions));
        summary.put("completionRate", safeRate(completions, plays));
        summary.put("catalogCoveragePct", activeSongs > 0 ? round2((uniqueItemsShown * 100.0) / activeSongs) : 0.0);
        summary.put("activeSongs", activeSongs);
        summary.put("uniqueItemsShown", uniqueItemsShown);
        summary.put("ndcgAt10", round4(overallNdcg));
        summary.put("explorationWinRate", explorationWinRate);
        summary.put("exploitWinRate", exploitWinRate);

        Map<String, Object> exp = new LinkedHashMap<>();
        exp.put("banditTrafficPct", experiment != null ? experiment.banditTrafficPct() : 0);
        exp.put("variants", List.of(RecommendationExperiment.VARIANT_CONTROL, RecommendationExperiment.VARIANT_BANDIT));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("range", range.json());
        out.put("experiment", exp);
        out.put("summary", summary);
        out.put("byVariant", byVariant);
        out.put("bySource", bySource);
        out.put("daily", daily);
        return out;
    }

    /** Manually triggers an idempotent rollup for today (UTC). */
    public Map<String, Object> refreshRollupToday() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        int updated = feedbackService != null ? feedbackService.rollupDailyMetrics(today) : 0;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("day", today.toString());
        m.put("rowsUpdated", updated);
        return m;
    }

    /** Computes mean NDCG@10 across all request_ids (clamping negative rewards to gain 0). */
    public static double computeMeanNdcgAt10(List<ImpressionOutcome> rows) {
        if (rows == null || rows.isEmpty()) return 0.0;
        Map<String, List<ImpressionOutcome>> byReq = new LinkedHashMap<>();
        for (ImpressionOutcome r : rows) {
            if (r.requestId() != null) byReq.computeIfAbsent(r.requestId(), k -> new ArrayList<>()).add(r);
        }
        double sum = 0.0;
        int counted = 0;
        for (List<ImpressionOutcome> group : byReq.values()) {
            double ndcg = ndcgAtK(group, 10);
            if (ndcg >= 0.0) {
                sum += ndcg;
                counted++;
            }
        }
        return counted > 0 ? sum / counted : 0.0;
    }

    private static Map<String, Double> computeNdcgByVariant(List<ImpressionOutcome> rows) {
        if (rows == null || rows.isEmpty()) return Map.of();
        Map<String, List<ImpressionOutcome>> byVariant = new HashMap<>();
        for (ImpressionOutcome r : rows) {
            byVariant.computeIfAbsent(r.surface() + "|" + r.algorithmVersion(), k -> new ArrayList<>()).add(r);
        }
        Map<String, Double> result = new HashMap<>();
        byVariant.forEach((k, v) -> result.put(k, computeMeanNdcgAt10(v)));
        return result;
    }

    static double ndcgAtK(List<ImpressionOutcome> group, int k) {
        List<ImpressionOutcome> byPos = group.stream()
                .filter(r -> r.position() >= 0 && r.position() < k)
                .sorted(Comparator.comparingInt(ImpressionOutcome::position))
                .toList();
        if (byPos.isEmpty()) return -1.0;

        double idcg = 0.0;
        List<Double> idealGains = byPos.stream()
                .map(r -> Math.max(0.0, r.reward()))
                .sorted(Comparator.reverseOrder())
                .toList();
        for (int i = 0; i < idealGains.size(); i++) {
            double gain = idealGains.get(i);
            if (gain > 0.0) idcg += gain / (Math.log(i + 2.0) / Math.log(2.0));
        }
        if (idcg == 0.0) return -1.0;

        double dcg = 0.0;
        for (ImpressionOutcome r : byPos) {
            double gain = Math.max(0.0, r.reward());
            if (gain > 0.0) dcg += gain / (Math.log(r.position() + 2.0) / Math.log(2.0));
        }
        return dcg / idcg;
    }

    private List<Map<String, Object>> fetchDailyMetricRows(LocalDate start, LocalDate end) {
        try {
            if (start == null) {
                return jdbc.sql("SELECT * FROM recommendation_daily_metrics ORDER BY day ASC")
                        .query().listOfRows();
            }
            return jdbc.sql("SELECT * FROM recommendation_daily_metrics WHERE day >= :s AND day <= :e ORDER BY day ASC")
                    .param("s", start).param("e", end).query().listOfRows();
        } catch (Exception e) {
            return List.of();
        }
    }

    private long countActiveSongs() {
        try {
            Long v = jdbc.sql("SELECT COUNT(*) FROM songs WHERE status = 'ACTIVE'")
                    .query(Long.class).single();
            return v != null ? v : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private long countUniqueItemsShown(LocalDate start, LocalDate end) {
        try {
            if (start == null) {
                Long v = jdbc.sql("SELECT COUNT(DISTINCT item_id) FROM recommendation_impressions")
                        .query(Long.class).single();
                return v != null ? v : 0L;
            }
            Long v = jdbc.sql("""
                    SELECT COUNT(DISTINCT item_id) FROM recommendation_impressions
                    WHERE created_at >= :s::date AND created_at < (:e::date + INTERVAL '1 day')
                    """)
                    .param("s", start).param("e", end).query(Long.class).single();
            return v != null ? v : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private List<ImpressionOutcome> fetchImpressionOutcomes(LocalDate start, LocalDate end) {
        try {
            String where = start == null ? "" :
                    "WHERE i.created_at >= :s::date AND i.created_at < (:e::date + INTERVAL '1 day')";
            var q = jdbc.sql("""
                    SELECT i.request_id, i.surface, i.algorithm_version, i.position, COALESCE(MAX(o.reward), 0) AS reward
                    FROM recommendation_impressions i
                    INNER JOIN recommendation_outcomes o ON o.impression_id = i.id
                    """ + where + """
                    GROUP BY i.request_id, i.surface, i.algorithm_version, i.position
                    LIMIT 10000
                    """);
            if (start != null) q = q.param("s", start).param("e", end);
            return q.query((rs, rowNum) -> new ImpressionOutcome(
                    rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getDouble(5)
            )).list();
        } catch (Exception e) {
            return List.of();
        }
    }

    private static void accumulate(Map<String, double[]> map, String key,
                                   long imp, long pl, long q, long comp, long fs,
                                   long lk, long dl, long sh, double rw) {
        double[] a = map.computeIfAbsent(key, k -> new double[9]);
        a[0] += imp; a[1] += pl; a[2] += q; a[3] += comp; a[4] += fs;
        a[5] += lk; a[6] += dl; a[7] += sh; a[8] += rw;
    }

    private static Map<String, Object> formatBucket(double[] a) {
        Map<String, Object> m = new LinkedHashMap<>();
        long imp = (long) a[0], pl = (long) a[1], q = (long) a[2], comp = (long) a[3], fs = (long) a[4];
        m.put("impressions", imp);
        m.put("plays", pl);
        m.put("qualifiedStreams", q);
        m.put("completions", comp);
        m.put("fastSkips10s", fs);
        m.put("likes", (long) a[5]);
        m.put("dislikes", (long) a[6]);
        m.put("shares", (long) a[7]);
        m.put("rewardSum", round2(a[8]));
        m.put("fastSkipRate", safeRate(fs, pl));
        m.put("qualifiedStreamRate", safeRate(q, imp));
        m.put("completionRate", safeRate(comp, pl));
        return m;
    }

    private static double safeRate(double num, double denom) {
        return denom > 0 ? round4(num / denom) : 0.0;
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String str(Object o) {
        return o == null ? "" : o.toString();
    }

    private static long lng(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static double dbl(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0.0;
    }
}
