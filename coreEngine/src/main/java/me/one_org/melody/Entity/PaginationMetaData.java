package me.one_org.melody.Entity;

import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Data;

/**
 * Kisi list ke total / active / blocked / deleted counts. Ab koi table nahi: PaginationMetaDataService
 * source table pe COUNT chala ke banata hai aur Redis me cache karta hai. updatedAt = kab gina gaya.
 */
@Data
public class PaginationMetaData {
    private String id;

    private String entityName;

    private long totalCount;

    private long activeCount;

    private long blockedCount;

    private long deletedCount;

    private LocalDateTime updatedAt;

    public PaginationMetaData() {
        super();
    }

    @Builder
    public PaginationMetaData(String id, String entityName, long totalCount, long activeCount,
                              long blockedCount, long deletedCount, LocalDateTime updatedAt) {
        super();
        this.id = id;
        this.entityName = entityName;
        this.totalCount = totalCount;
        this.activeCount = activeCount;
        this.blockedCount = blockedCount;
        this.deletedCount = deletedCount;
        this.updatedAt = updatedAt != null ? updatedAt : LocalDateTime.now();
    }
}
