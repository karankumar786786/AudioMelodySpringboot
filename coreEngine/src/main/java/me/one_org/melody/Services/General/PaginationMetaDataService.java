package me.one_org.melody.Services.General;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.one_org.melody.Entity.PaginationMetaData;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Repository.PaginationMetaDataRepository;

/**
 * Pagination ke counts (total / active / blocked / deleted) sambhalna.
 * Har list ke liye har baar COUNT(*) chalane ke bajaye, add/delete pe ye counters badalte hain.
 * Counts Redis me 5 minute cache rehte hain; badalte hi cache entry hata di jaati hai (@CacheEvict).
 */
@Service
@Slf4j
public class PaginationMetaDataService {

    private final PaginationMetaDataRepository repository;

    @PersistenceContext
    private EntityManager entityManager;

    public PaginationMetaDataService(PaginationMetaDataRepository repository) {
        this.repository = repository;
    }

    /** Kisi entity ke counts (cache me). Row na ho to 0 counts wali nayi row bana do. */
    @Cacheable(value = "paginationMetaData", key = "#entityName")
    public PaginationMetaData getMetaData(String entityName) {
        Optional<PaginationMetaData> existing = repository.findByEntityName(entityName);

        if (existing.isPresent()) {
            return existing.get();
        } else {
            PaginationMetaData meta = PaginationMetaData.builder()
                    .id(UUID.randomUUID().toString())
                    .entityName(entityName)
                    .totalCount(0L)
                    .activeCount(0L)
                    .blockedCount(0L)
                    .deletedCount(0L)
                    .build();
            repository.save(meta);
            return meta;
        }
    }

    /** Saare counts seedha set karo. */
    @Transactional
    @CacheEvict(value = "paginationMetaData", key = "#entityName")
    public void updateCounts(String entityName, long totalCount, long activeCount, long blockedCount, long deletedCount) {
        Optional<PaginationMetaData> existing = repository.findByEntityName(entityName);

        PaginationMetaData meta;
        if (existing.isPresent()) {
            meta = existing.get();
            meta.setTotalCount(totalCount);
            meta.setActiveCount(activeCount);
            meta.setBlockedCount(blockedCount);
            meta.setDeletedCount(deletedCount);
        } else {
            meta = PaginationMetaData.builder()
                    .id(UUID.randomUUID().toString())
                    .entityName(entityName)
                    .totalCount(totalCount)
                    .activeCount(activeCount)
                    .blockedCount(blockedCount)
                    .deletedCount(deletedCount)
                    .build();
        }
        repository.save(meta);
    }

    /** Ek naya item aaya: total +1 aur us status ka count +1. */
    @Transactional
    @CacheEvict(value = "paginationMetaData", key = "#entityName")
    public void incrementStatus(String entityName, StatusEnum status) {
        PaginationMetaData meta = getMetaData(entityName);
        meta.setTotalCount(meta.getTotalCount() + 1);

        StatusEnum currentStatus = status != null ? status : StatusEnum.ACTIVE;
        if (currentStatus == StatusEnum.ACTIVE) {
            meta.setActiveCount(meta.getActiveCount() + 1);
        } else if (currentStatus == StatusEnum.BLOCKED) {
            meta.setBlockedCount(meta.getBlockedCount() + 1);
        } else if (currentStatus == StatusEnum.DELETED) {
            meta.setDeletedCount(meta.getDeletedCount() + 1);
        }

        repository.save(meta);
    }

    /** Ek item gaya: total -1 aur us status ka count -1 (0 se neeche nahi). */
    @Transactional
    @CacheEvict(value = "paginationMetaData", key = "#entityName")
    public void decrementStatus(String entityName, StatusEnum status) {
        PaginationMetaData meta = getMetaData(entityName);
        meta.setTotalCount(Math.max(0L, meta.getTotalCount() - 1));

        StatusEnum currentStatus = status != null ? status : StatusEnum.ACTIVE;
        if (currentStatus == StatusEnum.ACTIVE) {
            meta.setActiveCount(Math.max(0L, meta.getActiveCount() - 1));
        } else if (currentStatus == StatusEnum.BLOCKED) {
            meta.setBlockedCount(Math.max(0L, meta.getBlockedCount() - 1));
        } else if (currentStatus == StatusEnum.DELETED) {
            meta.setDeletedCount(Math.max(0L, meta.getDeletedCount() - 1));
        }

        repository.save(meta);
    }

    /** Item ka status badla (jaise ACTIVE -> BLOCKED): purane status ka -1, naye ka +1. */
    @Transactional
    @CacheEvict(value = "paginationMetaData", key = "#entityName")
    public void transitionStatus(String entityName, StatusEnum oldStatus, StatusEnum newStatus) {
        if (oldStatus == newStatus) return;

        PaginationMetaData meta = getMetaData(entityName);

        StatusEnum oldS = oldStatus != null ? oldStatus : StatusEnum.ACTIVE;
        StatusEnum newS = newStatus != null ? newStatus : StatusEnum.ACTIVE;

        if (oldS == StatusEnum.ACTIVE) meta.setActiveCount(Math.max(0L, meta.getActiveCount() - 1));
        else if (oldS == StatusEnum.BLOCKED) meta.setBlockedCount(Math.max(0L, meta.getBlockedCount() - 1));
        else if (oldS == StatusEnum.DELETED) meta.setDeletedCount(Math.max(0L, meta.getDeletedCount() - 1));

        if (newS == StatusEnum.ACTIVE) meta.setActiveCount(meta.getActiveCount() + 1);
        else if (newS == StatusEnum.BLOCKED) meta.setBlockedCount(meta.getBlockedCount() + 1);
        else if (newS == StatusEnum.DELETED) meta.setDeletedCount(meta.getDeletedCount() + 1);

        repository.save(meta);
    }

    /* -------------------------------------------------------------------------
     * Poore database se counts dobara ginna
     * ------------------------------------------------------------------------- */

    /**
     * Songs, users, artists, playlists ke asli counts DB se dobara gin ke save karta hai,
     * aur saara paginationMetaData cache saaf karta hai taaki sab jagah sahi number dikhe.
     * Note: Jobs aur DeleteJobs ke counts Django admin sambhalta hai.
     */
    @Transactional
    @CacheEvict(value = "paginationMetaData", allEntries = true)
    public Map<String, PaginationMetaData> syncAllMetadata() {
        log.info("Starting complete reconciliation of pagination_metadata table...");
        Map<String, PaginationMetaData> results = new LinkedHashMap<>();

        // 1. Songs
        results.put("SongsEntity", syncEntityCounts("SongsEntity",
                "SELECT COUNT(s) FROM Song s",
                "SELECT COUNT(s) FROM Song s WHERE s.status = me.one_org.melody.Enums.StatusEnum.ACTIVE",
                "SELECT COUNT(s) FROM Song s WHERE s.status = me.one_org.melody.Enums.StatusEnum.BLOCKED",
                "SELECT COUNT(s) FROM Song s WHERE s.status = me.one_org.melody.Enums.StatusEnum.DELETED"));

        // 2. Users
        results.put("UsersEntity", syncEntityCounts("UsersEntity",
                "SELECT COUNT(u) FROM User u",
                "SELECT COUNT(u) FROM User u WHERE u.status = me.one_org.melody.Enums.StatusEnum.ACTIVE",
                "SELECT COUNT(u) FROM User u WHERE u.status = me.one_org.melody.Enums.StatusEnum.BLOCKED",
                "SELECT COUNT(u) FROM User u WHERE u.status = me.one_org.melody.Enums.StatusEnum.DELETED"));

        // 3. Artists
        results.put("ArtistsEntity", syncEntityCounts("ArtistsEntity",
                "SELECT COUNT(a) FROM Artist a",
                "SELECT COUNT(a) FROM Artist a WHERE a.status = me.one_org.melody.Enums.StatusEnum.ACTIVE",
                "SELECT COUNT(a) FROM Artist a WHERE a.status = me.one_org.melody.Enums.StatusEnum.BLOCKED",
                "SELECT COUNT(a) FROM Artist a WHERE a.status = me.one_org.melody.Enums.StatusEnum.DELETED"));

        // 4. Playlists
        results.put("PlaylistsEntity", syncEntityCounts("PlaylistsEntity",
                "SELECT COUNT(p) FROM Playlist p",
                "SELECT COUNT(p) FROM Playlist p WHERE p.status = me.one_org.melody.Enums.StatusEnum.ACTIVE",
                "SELECT COUNT(p) FROM Playlist p WHERE p.status = me.one_org.melody.Enums.StatusEnum.BLOCKED",
                "SELECT COUNT(p) FROM Playlist p WHERE p.status = me.one_org.melody.Enums.StatusEnum.DELETED"));

        log.info("pagination_metadata table reconciliation complete: {}", results);
        return results;
    }

    /** Diye gaye JPQL count queries chala ke ek entity ke counts save karo. */
    private PaginationMetaData syncEntityCounts(String entityName, String totalQuery, String activeQuery, String blockedQuery, String deletedQuery) {
        long total = entityManager.createQuery(totalQuery, Long.class).getSingleResult();
        long active = entityManager.createQuery(activeQuery, Long.class).getSingleResult();
        long blocked = entityManager.createQuery(blockedQuery, Long.class).getSingleResult();
        long deleted = entityManager.createQuery(deletedQuery, Long.class).getSingleResult();

        updateCounts(entityName, total, active, blocked, deleted);
        return getMetaData(entityName);
    }
}
