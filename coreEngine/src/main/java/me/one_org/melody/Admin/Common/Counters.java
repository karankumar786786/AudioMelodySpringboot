package me.one_org.melody.Admin.Common;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * pagination_metadata ke counters (Django PaginationMetadataService jaisa): status string me aata hai
 * (ACTIVE / BLOCKED / DELETED; baaki jaise PENDING sirf total pe asar karte hain).
 * Har badlaav ke baad app API ka "paginationMetaData::<entity>" cache hatao.
 * Ek hi UPDATE me badlaav - do admin saath me badlein to bhi ginti nahi bigadti.
 */
@Component
@Slf4j
public class Counters {

    private final JdbcClient jdbc;
    private final ObjectProvider<CacheManager> caches;

    public Counters(JdbcClient jdbc, ObjectProvider<CacheManager> caches) {
        this.jdbc = jdbc;
        this.caches = caches;
    }

    public void increment(String entity, String status) {
        add(entity, 1, column(status), 1);
    }

    public void decrement(String entity, String status) {
        add(entity, -1, column(status), -1);
    }

    /** Status badla: purane ka -1, naye ka +1 (total wahi). */
    public void transition(String entity, String oldStatus, String newStatus) {
        String from = column(oldStatus);
        String to = column(newStatus);
        if (upper(oldStatus).equals(upper(newStatus))) return;
        ensureRow(entity);
        StringBuilder set = new StringBuilder();
        if (from != null) set.append(from).append(" = greatest(0, ").append(from).append(" - 1)");
        if (to != null) {
            if (!set.isEmpty()) set.append(", ");
            set.append(to).append(" = ").append(to).append(" + 1");
        }
        if (set.isEmpty()) return;
        run("UPDATE pagination_metadata SET " + set + " WHERE entity_name = :e", entity);
    }

    public void incrementJob() { increment("JobsEntity", "ACTIVE"); }
    public void incrementDeleteJob() { increment("DeleteJobsEntity", "ACTIVE"); }
    public void transitionJob(String oldStatus, String newStatus) {
        transition("JobsEntity", oldStatus == null ? "PENDING" : oldStatus, newStatus);
    }
    public void transitionDeleteJob(String oldStatus, String newStatus) {
        transition("DeleteJobsEntity", oldStatus == null ? "PENDING" : oldStatus, newStatus);
    }

    /** Ek entity ke counts ({"id", "entityName", "totalCount", ...}); row na ho to null. */
    public Map<String, Object> meta(String entity) {
        return jdbc.sql("SELECT * FROM pagination_metadata WHERE entity_name = :e LIMIT 1").param("e", entity)
                .query().listOfRows().stream().findFirst().map(Counters::json).orElse(null);
    }

    /** Ginti seedha set karo (sync-metadata). */
    public Map<String, Object> set(String entity, long total, long active, long blocked, long deleted) {
        ensureRow(entity);
        jdbc.sql("""
                UPDATE pagination_metadata SET total_count = :t, active_count = :a, blocked_count = :b, deleted_count = :d
                 WHERE entity_name = :e
                """).param("t", total).param("a", active).param("b", blocked).param("d", deleted).param("e", entity).update();
        evict(entity);
        return meta(entity);
    }

    /** Django format_paginated_response wala meta dict. */
    public static Map<String, Object> json(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id"));
        m.put("entityName", r.get("entity_name"));
        m.put("totalCount", num(r.get("total_count")));
        m.put("activeCount", num(r.get("active_count")));
        m.put("blockedCount", num(r.get("blocked_count")));
        m.put("deletedCount", num(r.get("deleted_count")));
        return m;
    }

    public void evict(String entity) {
        CacheManager cm = caches.getIfAvailable();
        Cache cache = cm == null ? null : cm.getCache("paginationMetaData");
        if (cache == null) return;
        try {
            cache.evict(entity);
        } catch (RuntimeException e) {
            log.warn("Could not evict pagination cache for {}: {}", entity, e.getMessage());
        }
    }

    private void add(String entity, int totalDelta, String col, int colDelta) {
        ensureRow(entity);
        String set = "total_count = greatest(0, total_count + " + totalDelta + ")";
        if (col != null) set += ", " + col + " = greatest(0, " + col + " + " + colDelta + ")";
        run("UPDATE pagination_metadata SET " + set + " WHERE entity_name = :e", entity);
    }

    private void run(String sql, String entity) {
        try {
            jdbc.sql(sql).param("e", entity).update();
        } catch (RuntimeException e) {
            // Django bhi counter fail hone pe sirf warning deta tha - asli kaam nahi rukta
            log.warn("Counter update failed for {}: {}", entity, e.getMessage());
        }
        evict(entity);
    }

    private void ensureRow(String entity) {
        try {
            jdbc.sql("""
                    INSERT INTO pagination_metadata (id, entity_name, total_count, active_count, blocked_count, deleted_count)
                    SELECT :id, :e, 0, 0, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM pagination_metadata WHERE entity_name = :e)
                    """).param("id", UUID.randomUUID().toString()).param("e", entity).update();
        } catch (RuntimeException e) {
            // Doosri request ne isi waqt row bana di (entity_name unique hai) - koi baat nahi
            log.debug("pagination_metadata row for {} already there: {}", entity, e.getMessage());
        }
    }

    private static String column(String status) {
        return switch (upper(status)) {
            case "ACTIVE" -> "active_count";
            case "BLOCKED" -> "blocked_count";
            case "DELETED" -> "deleted_count";
            default -> null;
        };
    }

    private static String upper(String s) {
        return s == null ? "" : s.trim().toUpperCase();
    }

    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }
}
