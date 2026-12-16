package me.one_org.melody.Admin.Dashboard;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin dashboard, system health, global search, aur audioProcessing ka heartbeat (Django dashboard/urls.py).
 * /admin/** aur /webhook/** admin security chain ke peeche hain (heartbeat service API key se aata hai).
 */
@RestController
public class DashboardController {

    private final DashboardService dashboard;
    private final SystemHealthService health;

    public DashboardController(DashboardService dashboard, SystemHealthService health) {
        this.dashboard = dashboard;
        this.health = health;
    }

    @GetMapping("/admin/dashboard/stats")
    public Map<String, Object> stats() {
        return dashboard.stats();
    }

    @GetMapping("/admin/system/health")
    public Map<String, Object> systemHealth() {
        return health.health();
    }

    @GetMapping("/admin/search")
    public Map<String, Object> search(@RequestParam(name = "q", required = false) String q) {
        return dashboard.search(q);
    }

    /** audioProcessing ka heartbeat (X-API-KEY se). */
    @PostMapping("/webhook/telemetry/heartbeat")
    public Map<String, Object> heartbeat(@RequestBody(required = false) Map<String, Object> body) {
        return health.recordHeartbeat(body);
    }
}
