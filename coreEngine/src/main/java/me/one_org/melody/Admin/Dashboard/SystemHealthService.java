package me.one_org.melody.Admin.Dashboard;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Admin dashboard ki system health: coreEngine (DB + Redis) aur audioProcessing ki live telemetry.
 *
 * <p>audioProcessing har ~10-60 second heartbeat bhejta hai (/webhook/telemetry/heartbeat). Sabse naya heartbeat
 * memory me 150 second tak rakhte hain (coreEngine ek hi instance hai, Redis ki zaroorat nahi). Heartbeat na ho to
 * audioProcessing ka /health seedha ping karte hain. JSON keys Django jaisi ("adminBackend" ab coreEngine ki halat).
 */
@Service
@Slf4j
public class SystemHealthService {

    static final Duration TELEMETRY_TTL = Duration.ofSeconds(150);

    private final JdbcClient jdbc;
    private final RedisConnectionFactory redis;
    private final String audioProcessingUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final AtomicReference<Map<String, Object>> lastHeartbeat = new AtomicReference<>();
    private volatile Instant lastHeartbeatAt = Instant.EPOCH;

    public SystemHealthService(JdbcClient jdbc, RedisConnectionFactory redis,
                               @Value("${AUDIO_PROCESSING_URL:http://localhost:5010}") String audioProcessingUrl) {
        this.jdbc = jdbc;
        this.redis = redis;
        String base = audioProcessingUrl == null ? "" : audioProcessingUrl.trim().replaceAll("/+$", "");
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            base = (base.contains("one-org.me") ? "https://" : "http://") + base;
        }
        this.audioProcessingUrl = base;
    }

    /** audioProcessing ka heartbeat save karo aur ack lautao (Django jaisa). */
    public Map<String, Object> recordHeartbeat(Map<String, Object> data) {
        Map<String, Object> d = data == null ? Map.of() : data;
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("service", "audioProcessing");
        t.put("status", d.getOrDefault("status", "UP"));
        // Alert "pipeline heartbeat missing" isi counter pe chalta hai (pehle Django bhejta tha)
        io.micrometer.core.instrument.Metrics.counter("audio.processing.heartbeats.received",
                "status", String.valueOf(t.get("status"))).increment();
        t.put("cpuUtilization", num(d.get("cpuUtilization")));
        t.put("memoryUsedMb", d.getOrDefault("memoryUsedMb", 0));
        t.put("memoryTotalMb", d.getOrDefault("memoryTotalMb", 0));
        t.put("memoryUsagePercent", num(d.get("memoryUsagePercent")));
        t.put("activeJobs", (int) num(d.get("activeJobs")));
        t.put("concurrencyLimit", d.get("concurrencyLimit") == null ? 2 : (int) num(d.get("concurrencyLimit")));
        t.put("uptimeSeconds", (long) num(d.get("uptimeSeconds")));
        t.put("receivedAt", Instant.now().toString());
        t.put("timestamp", d.getOrDefault("timestamp", Instant.now().toString()));
        lastHeartbeat.set(t);
        lastHeartbeatAt = Instant.now();

        Map<String, Object> ack = new LinkedHashMap<>();
        ack.put("status", "PONG");
        ack.put("ack", true);
        ack.put("serverTime", Instant.now().toString());
        ack.put("adminStatus", "UP");
        return ack;
    }

    /** Dashboard ke liye poori health. */
    public Map<String, Object> health() {
        boolean db = false;
        try {
            jdbc.sql("SELECT 1").query(Integer.class).single();
            db = true;
        } catch (Exception e) {
            log.error("DB health check failed: {}", e.getMessage());
        }
        boolean cache = false;
        try (var c = redis.getConnection()) {
            c.ping();
            cache = true;
        } catch (Exception e) {
            log.error("Redis health check failed: {}", e.getMessage());
        }
        Map<String, Object> core = new LinkedHashMap<>();
        core.put("status", db && cache ? "UP" : (db || cache ? "DEGRADED" : "DOWN"));
        core.put("dbConnected", db);
        core.put("redisConnected", cache);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("timestamp", Instant.now().toString());
        out.put("adminBackend", core);
        out.put("audioProcessing", audioTelemetry());
        return out;
    }

    private Map<String, Object> audioTelemetry() {
        Map<String, Object> hb = lastHeartbeat.get();
        if (hb != null && lastHeartbeatAt.isAfter(Instant.now().minus(TELEMETRY_TTL))) return hb;

        Map<String, Object> t = new LinkedHashMap<>();
        t.put("service", "audioProcessing");
        long start = System.nanoTime();
        try {
            HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(audioProcessingUrl + "/health"))
                    .timeout(Duration.ofMillis(2500)).GET().build(), HttpResponse.BodyHandlers.ofString());
            long latency = (System.nanoTime() - start) / 1_000_000;
            if (res.statusCode() == 200) {
                @SuppressWarnings("unchecked")
                Map<String, Object> p = res.headers().firstValue("content-type").orElse("").startsWith("application/json")
                        ? json.readValue(res.body(), Map.class) : Map.of();
                t.put("status", "UP");
                t.put("cpuUtilization", num(p.get("cpuUtilization")));
                t.put("memoryUsedMb", p.getOrDefault("memoryUsedMb", 0));
                t.put("memoryTotalMb", p.getOrDefault("memoryTotalMb", 0));
                t.put("memoryUsagePercent", num(p.get("memoryUsagePercent")));
                t.put("activeJobs", (int) num(p.get("activeJobs")));
                t.put("concurrencyLimit", p.get("concurrencyLimit") == null ? 2 : (int) num(p.get("concurrencyLimit")));
                t.put("lastHeartbeat", p.getOrDefault("timestamp", Instant.now().toString()));
                t.put("latencyMs", latency);
                return t;
            }
            return down(t, "audioProcessing health returned HTTP " + res.statusCode());
        } catch (Exception e) {
            return down(t, "No heartbeat received in the last " + TELEMETRY_TTL.toSeconds() + " seconds");
        }
    }

    private static Map<String, Object> down(Map<String, Object> t, String error) {
        t.put("status", "DOWN");
        t.put("cpuUtilization", 0.0);
        t.put("memoryUsedMb", 0);
        t.put("activeJobs", 0);
        t.put("concurrencyLimit", 2);
        t.put("error", error);
        return t;
    }

    private static double num(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        try {
            return o == null ? 0.0 : Double.parseDouble(o.toString());
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
