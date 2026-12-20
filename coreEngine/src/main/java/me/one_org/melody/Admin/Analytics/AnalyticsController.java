package me.one_org.melody.Admin.Analytics;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /admin/song/{id}/analytics, /admin/analytics/overview, /admin/analytics/recommendations */
@RestController
public class AnalyticsController {

    private final AnalyticsService analytics;
    private final RecommendationMetricsService recommendationMetrics;

    @Autowired
    public AnalyticsController(
            AnalyticsService analytics,
            @Autowired(required = false) RecommendationMetricsService recommendationMetrics) {
        this.analytics = analytics;
        this.recommendationMetrics = recommendationMetrics;
    }

    /** Backward-compatible 1-arg constructor. */
    public AnalyticsController(AnalyticsService analytics) {
        this(analytics, null);
    }

    @GetMapping("/admin/song/{id}/analytics")
    public Map<String, Object> song(@PathVariable String id, @RequestParam(required = false) String range) {
        return analytics.song(id, range);
    }

    @GetMapping("/admin/analytics/overview")
    public Map<String, Object> overview(@RequestParam(required = false) String range) {
        return analytics.overview(range);
    }

    @GetMapping("/admin/analytics/recommendations")
    public Map<String, Object> recommendations(@RequestParam(required = false) String range) {
        return recommendationMetrics != null ? recommendationMetrics.overview(range) : Map.of();
    }

    @PostMapping("/admin/analytics/recommendations/rollup")
    public Map<String, Object> refreshRecommendationRollup() {
        return recommendationMetrics != null ? recommendationMetrics.refreshRollupToday() : Map.of();
    }
}
