package me.one_org.melody.Admin.Common;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.AlgoliaSearch.AlgoliaSearch;
import me.one_org.melody.Recommendation.Recombee;
import me.one_org.melody.Repository.SongsRepository;

/**
 * Admin ne song badla -> Algolia (search) aur Recombee (recommendations) me bhi update karo,
 * aur app API ke purane cache entries hatao (pehle Django ye cache nahi hata pata tha, ab ek hi backend hai).
 * Engine fail ho to sirf warning: DB me badlaav ho chuka hai, catalog health / reindex baad me theek kar dete hain.
 */
@Component
@Slf4j
public class EngineSync {

    private final SongsRepository songs;
    private final AlgoliaSearch algolia;
    private final Recombee recombee;
    private final ObjectProvider<CacheManager> caches;

    private final me.one_org.melody.Repository.ArtistsRepository artists;
    private final me.one_org.melody.Repository.PlaylistsRepository playlists;

    public EngineSync(SongsRepository songs, me.one_org.melody.Repository.ArtistsRepository artists,
                      me.one_org.melody.Repository.PlaylistsRepository playlists, AlgoliaSearch algolia, Recombee recombee,
                      ObjectProvider<CacheManager> caches) {
        this.songs = songs;
        this.artists = artists;
        this.playlists = playlists;
        this.algolia = algolia;
        this.recombee = recombee;
        this.caches = caches;
    }

    public void song(String songId) {
        evict("songs", songId);
        clear("featured_songs");
        songs.findById(songId).ifPresent(song -> {
            try {
                algolia.save(song);
            } catch (Exception e) {
                log.warn("Algolia update failed for song {}: {}", songId, e.getMessage());
            }
            try {
                recombee.saveSong(song);
            } catch (Exception e) {
                log.warn("Recombee update failed for song {}: {}", songId, e.getMessage());
            }
        });
    }

    /** Artist badla: Algolia + app API cache. */
    public void artist(String id) {
        evict("artists", id);
        clear("artist_lists");
        artists.findById(id).ifPresent(a -> {
            try { algolia.save(a); } catch (Exception e) { log.warn("Algolia update failed for artist {}: {}", id, e.getMessage()); }
        });
    }

    /** Playlist badli: Algolia + app API cache. */
    public void playlist(String id) {
        evict("playlists", id);
        clear("playlist_lists");
        playlists.findById(id).ifPresent(p -> {
            try { algolia.save(p); } catch (Exception e) { log.warn("Algolia update failed for playlist {}: {}", id, e.getMessage()); }
        });
    }

    /** Abhi DB me na bana song (job ki values) Recombee me. Fail = warning, pipeline nahi rukti. */
    public void pushRecommendation(me.one_org.melody.Entity.Song song) {
        try {
            recombee.saveSong(song);
        } catch (Exception e) {
            log.warn("Recombee save failed for song {}: {}", song.getId(), e.getMessage());
        }
    }

    /** Abhi DB me na bana song (job ki values) Algolia me. Fail = warning. */
    public void pushSearch(me.one_org.melody.Entity.Song song) {
        try {
            algolia.save(song);
        } catch (Exception e) {
            log.warn("Algolia save failed for song {}: {}", song.getId(), e.getMessage());
        }
    }

    /** Song ko search + recommendations se hatao (Algolia record, Recombee item). Fail = warning. */
    public void removeSong(String songId) {
        removeFromSearch(songId);
        try {
            recombee.delete(songId);
        } catch (Exception e) {
            log.warn("Recombee delete failed for {}: {}", songId, e.getMessage());
        }
        evict("songs", songId);
    }

    /** Koi bhi record (song / artist / playlist) Algolia se hatao. */
    public void removeFromSearch(String id) {
        try {
            algolia.delete(id);
        } catch (RuntimeException e) {
            log.warn("Algolia delete failed for {}: {}", id, e.getMessage());
        }
    }

    /** Kai songs ek batch me bhejo (catalog health resync). Har engine ki ginti ya error. */
    public record PushResult(Integer algolia, Integer recombee, java.util.Map<String, String> errors) {}

    public PushResult pushSongs(java.util.List<String> ids, boolean toAlgolia, boolean toRecombee) {
        var list = songs.findAllByIds(ids);
        Integer a = null;
        Integer r = null;
        var errors = new java.util.LinkedHashMap<String, String>();
        if (toAlgolia) {
            try { algolia.reindexAllSongs(list); a = list.size(); }
            catch (Exception e) { errors.put("algolia", String.valueOf(e.getMessage())); }
        }
        if (toRecombee) {
            try { recombee.reindexAll(list); r = list.size(); }
            catch (Exception e) { errors.put("recombee", String.valueOf(e.getMessage())); }
        }
        list.forEach(s -> evict("songs", s.getId()));
        return new PushResult(a, r, errors);
    }

    public void evict(String cacheName, Object key) {
        Cache c = cache(cacheName);
        if (c != null) {
            try { c.evict(key); } catch (RuntimeException e) { log.debug("evict {} failed: {}", cacheName, e.getMessage()); }
        }
    }

    public void clear(String cacheName) {
        Cache c = cache(cacheName);
        if (c != null) {
            try { c.clear(); } catch (RuntimeException e) { log.debug("clear {} failed: {}", cacheName, e.getMessage()); }
        }
    }

    private Cache cache(String name) {
        CacheManager cm = caches.getIfAvailable();
        return cm == null ? null : cm.getCache(name);
    }
}
