package me.one_org.melody.Services.General;

import java.util.Map;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Entity.PaginationMetaData;

/**
 * Lists ke counts (total / active / blocked / deleted) - seedha source table pe COUNT, Redis me 5 minute cache.
 *
 * Pehle ye ek alag pagination_metadata table me +1/-1 counters the. Wo counters bahak jaate the (kisi raaste
 * pe update choot gaya to ginti galat), aur har write pe ek extra UPDATE lagta tha. Ab ginti hamesha asli
 * rows se aati hai; data badle to bas cache entry hatao ({@link #evict}), agli read dobara gin legi.
 *
 * Entity names (purane hi, taaki API response same rahe):
 * SongsEntity, ArtistsEntity, PlaylistsEntity, UsersEntity, ArtistSongs_{artistId}, PlaylistSongs_{playlistId}.
 */
@Service
public class PaginationMetaDataService {

    public static final String CACHE = "paginationMetaData";

    private static final Map<String, String> STATUS_TABLES = Map.of(
            "SongsEntity", "songs",
            "ArtistsEntity", "artists",
            "PlaylistsEntity", "playlists",
            "UsersEntity", "users");

    private static final String ARTIST_SONGS = "ArtistSongs_";
    private static final String PLAYLIST_SONGS = "PlaylistSongs_";

    private final JdbcClient jdbc;

    public PaginationMetaDataService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Ek entity ke counts (cache me 5 minute). Anjaana naam = IllegalArgumentException. */
    @Cacheable(value = CACHE, key = "#entityName")
    public PaginationMetaData getMetaData(String entityName) {
        return count(entityName);
    }

    /** Is entity ka data badla: cache hatao, agli read COUNT dobara chalayegi. */
    @CacheEvict(value = CACHE, key = "#entityName")
    public void evict(String entityName) {
        // Kaam annotation karta hai
    }

    /** Saare cached counts hatao (admin "sync metadata"). */
    @CacheEvict(value = CACHE, allEntries = true)
    public void evictAll() {
        // Kaam annotation karta hai
    }

    /** Is naam ko gin sakte hain? (purane write-only naam jaise JobsEntity ke liye false) */
    public static boolean knows(String entityName) {
        return entityName != null && (STATUS_TABLES.containsKey(entityName)
                || entityName.startsWith(ARTIST_SONGS) || entityName.startsWith(PLAYLIST_SONGS));
    }

    PaginationMetaData count(String entityName) {
        String table = entityName == null ? null : STATUS_TABLES.get(entityName);
        if (table != null) {
            // Table ka naam upar wali fixed list se aata hai, user input se nahi
            Map<String, Object> r = jdbc.sql("""
                    SELECT count(*) AS t,
                           coalesce(sum(CASE WHEN status = 'ACTIVE' THEN 1 ELSE 0 END), 0) AS a,
                           coalesce(sum(CASE WHEN status = 'BLOCKED' THEN 1 ELSE 0 END), 0) AS b,
                           coalesce(sum(CASE WHEN status = 'DELETED' THEN 1 ELSE 0 END), 0) AS d
                      FROM %s""".formatted(table)).query().singleRow();
            return meta(entityName, num(r.get("t")), num(r.get("a")), num(r.get("b")), num(r.get("d")));
        }
        if (entityName != null && entityName.startsWith(PLAYLIST_SONGS)) {
            long c = jdbc.sql("SELECT count(*) FROM playlist_songs WHERE playlist_id = :id")
                    .param("id", entityName.substring(PLAYLIST_SONGS.length())).query(Long.class).single();
            return meta(entityName, c, c, 0, 0);
        }
        if (entityName != null && entityName.startsWith(ARTIST_SONGS)) {
            // Artist ke ACTIVE songs: artist_name barabar ho ya naam andar ho (featured artists)
            long c = jdbc.sql("""
                    SELECT count(*) FROM songs s JOIN artists a ON a.id = :id
                     WHERE s.status = 'ACTIVE'
                       AND (lower(s.artist_name) = lower(a.name)
                            OR s.artist_name ILIKE '%' || replace(replace(replace(a.name, '\\', '\\\\'), '%', '\\%'), '_', '\\_') || '%')
                    """).param("id", entityName.substring(ARTIST_SONGS.length())).query(Long.class).single();
            return meta(entityName, c, c, 0, 0);
        }
        throw new IllegalArgumentException("Unknown pagination entity: " + entityName);
    }

    private static PaginationMetaData meta(String entityName, long total, long active, long blocked, long deleted) {
        return PaginationMetaData.builder()
                .id("meta_" + entityName)
                .entityName(entityName)
                .totalCount(total)
                .activeCount(active)
                .blockedCount(blocked)
                .deletedCount(deleted)
                .build();
    }

    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }
}
