package me.one_org.melody.Admin.Catalog;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** /admin/catalog/health (+ /resync, /reprocess). */
@RestController
@RequestMapping("/admin/catalog")
public class CatalogHealthController {

    private final CatalogHealthService health;

    public CatalogHealthController(CatalogHealthService health) {
        this.health = health;
    }

    @GetMapping("/health")
    public Map<String, Object> health(@RequestParam Map<String, String> q) {
        return health.health(q.get("page"), q.get("size"), q.get("issue"), q.get("match"), q.get("status"), q.get("search"));
    }

    @PostMapping("/resync")
    public ResponseEntity<Map<String, Object>> resync(@RequestBody Map<String, Object> body) {
        CatalogHealthService.HttpResult r = health.resync(body);
        return ResponseEntity.status(r.status()).body(r.body());
    }

    @PostMapping("/reprocess")
    public Map<String, Object> reprocess(@RequestBody Map<String, Object> body) {
        return health.reprocess(body);
    }
}
