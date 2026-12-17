package me.one_org.melody.Admin.Common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Entity.PaginationMetaData;
import me.one_org.melody.Services.General.PaginationMetaDataService;

/**
 * Admin ke list counts. Ginti PaginationMetaDataService karta hai (source table pe COUNT + Redis cache).
 *
 * increment / decrement / transition / set purane +1/-1 counters ke naam hain; ab inka kaam bas itna hai ki
 * us entity ka cache hata dein, taaki agli read nayi ginti dikhaye. Call sites isliye nahi badle.
 */
@Component
@Slf4j
public class Counters {

    private final PaginationMetaDataService pagination;

    public Counters(PaginationMetaDataService pagination) {
        this.pagination = pagination;
    }

    public void increment(String entity, String status) {
        evict(entity);
    }

    public void decrement(String entity, String status) {
        evict(entity);
    }

    public void transition(String entity, String oldStatus, String newStatus) {
        evict(entity);
    }

    /** Ek entity ke counts ({"id", "entityName", "totalCount", ...}); anjaana naam ho to null. */
    public Map<String, Object> meta(String entity) {
        if (!PaginationMetaDataService.knows(entity)) return null;
        return json(pagination.getMetaData(entity));
    }

    /** Naye artist / playlist pe "0 songs": ab kuch set nahi karna, bas cache hatao aur taaza ginti lautao. */
    public Map<String, Object> set(String entity, long total, long active, long blocked, long deleted) {
        evict(entity);
        return meta(entity);
    }

    /** Django format_paginated_response wala meta dict. */
    public static Map<String, Object> json(PaginationMetaData p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("entityName", p.getEntityName());
        m.put("totalCount", p.getTotalCount());
        m.put("activeCount", p.getActiveCount());
        m.put("blockedCount", p.getBlockedCount());
        m.put("deletedCount", p.getDeletedCount());
        return m;
    }

    public void evict(String entity) {
        if (!PaginationMetaDataService.knows(entity)) return;
        try {
            pagination.evict(entity);
        } catch (RuntimeException e) {
            // Redis down ho to bhi asli kaam (save/delete) nahi rukna chahiye; 5 minute me TTL khud hata dega
            log.warn("Could not evict pagination cache for {}: {}", entity, e.getMessage());
        }
    }
}
