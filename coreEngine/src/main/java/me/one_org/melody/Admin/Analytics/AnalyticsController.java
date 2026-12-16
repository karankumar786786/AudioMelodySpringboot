package me.one_org.melody.Admin.Analytics;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /admin/song/{id}/analytics?range=7d|30d|90d|all aur GET /admin/analytics/overview?range=... */
@RestController
public class AnalyticsController {

    private final AnalyticsService analytics;

    public AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/admin/song/{id}/analytics")
    public Map<String, Object> song(@PathVariable String id, @RequestParam(required = false) String range) {
        return analytics.song(id, range);
    }

    @GetMapping("/admin/analytics/overview")
    public Map<String, Object> overview(@RequestParam(required = false) String range) {
        return analytics.overview(range);
    }
}
