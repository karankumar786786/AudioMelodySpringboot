package me.one_org.melody.Recommendation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Real-time per-user session memory in Redis ({@code rec:session:{userId}}, TTL 2h).
 * Closes the hourly UserTaste lag for active listeners:
 * <ul>
 *   <li>{@code recent_artists}: last 15 artist tokens (cross-batch cooldown)</li>
 *   <li>{@code recent_songs}: last 30 song IDs (avoid re-queueing tracks just played)</li>
 *   <li>{@code skipped_songs}: songs fast-skipped (&lt;= 10s) or disliked this session</li>
 *   <li>{@code skipped_artists}: artist tokens with fast/mid-skip or dislike penalties</li>
 *   <li>{@code audio_drift}: EMA of engaged plays (ratio &gt;= 0.50, alpha = 0.45)</li>
 * </ul>
 * Completely best-effort: if Redis is absent or fails, every method degrades to a safe no-op.
 */
@Service
@Slf4j
public class SessionTasteStore {

    public static final String KEY_PREFIX = "rec:session:";
    public static final Duration SESSION_TTL = Duration.ofHours(2);

    static final String FIELD_RECENT_ARTISTS = "recent_artists";
    static final String FIELD_RECENT_SONGS = "recent_songs";
    static final String FIELD_SKIPPED_SONGS = "skipped_songs";
    static final String FIELD_SKIPPED_ARTISTS = "skipped_artists";
    static final String FIELD_AUDIO_DRIFT = "audio_drift";

    static final int MAX_RECENT_ARTISTS = 15;
    static final int MAX_RECENT_SONGS = 30;
    static final int MAX_SKIPPED_SONGS = 30;
    static final int MAX_SKIPPED_ARTISTS = 20;
    static final double AUDIO_DRIFT_ALPHA = 0.45;
    static final double FAST_SKIP_PENALTY = 1.0;
    static final double MID_SKIP_PENALTY = 0.4;
    static final double DISLIKE_PENALTY = 1.5;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};
    private static final TypeReference<LinkedHashMap<String, Double>> DOUBLE_MAP = new TypeReference<>() {};

    private final StringRedisTemplate redis;
    private final Executor executor;

    /** Immutable snapshot of a user's live session memory. */
    public record SessionTaste(
            List<String> recentArtists,
            List<String> recentSongs,
            Set<String> skippedSongs,
            Map<String, Double> skippedArtists,
            AudioProfile audioDrift) {

        public static SessionTaste empty() {
            return new SessionTaste(List.of(), List.of(), Set.of(), Map.of(), null);
        }

        public boolean isEmpty() {
            return (recentArtists == null || recentArtists.isEmpty())
                    && (recentSongs == null || recentSongs.isEmpty())
                    && (skippedSongs == null || skippedSongs.isEmpty())
                    && (skippedArtists == null || skippedArtists.isEmpty())
                    && (audioDrift == null || !audioDrift.hasAny());
        }
    }

    @Autowired
    public SessionTasteStore(@Autowired(required = false) StringRedisTemplate redis) {
        this(redis, Executors.newVirtualThreadPerTaskExecutor());
    }

    /** Constructor for deterministic unit testing with a synchronous executor. */
    public SessionTasteStore(StringRedisTemplate redis, Executor executor) {
        this.redis = redis;
        this.executor = executor != null ? executor : Runnable::run;
    }

    public SessionTaste get(String userId) {
        if (redis == null || isBlankOrAnon(userId)) {
            return SessionTaste.empty();
        }
        try {
            HashOperations<String, Object, Object> ops = redis.opsForHash();
            Map<Object, Object> entries = ops.entries(key(userId));
            if (entries == null || entries.isEmpty()) {
                return SessionTaste.empty();
            }
            return new SessionTaste(
                    readList(entries.get(FIELD_RECENT_ARTISTS)),
                    readList(entries.get(FIELD_RECENT_SONGS)),
                    new LinkedHashSet<>(readList(entries.get(FIELD_SKIPPED_SONGS))),
                    readMap(entries.get(FIELD_SKIPPED_ARTISTS)),
                    AudioProfile.fromMap(readMap(entries.get(FIELD_AUDIO_DRIFT))));
        } catch (Exception e) {
            log.debug("[SESSION-TASTE] Failed to read session for {}: {}", userId, e.getMessage());
            return SessionTaste.empty();
        }
    }

    public void recordPlayAsync(String userId, String songId, String artistName, double ratio, AudioProfile audio) {
        if (redis == null || isBlankOrAnon(userId) || songId == null || songId.isBlank()) return;
        executor.execute(() -> recordPlay(userId, songId, artistName, ratio, audio));
    }

    public void recordPlay(String userId, String songId, String artistName, double ratio, AudioProfile audio) {
        if (redis == null || isBlankOrAnon(userId) || songId == null || songId.isBlank()) return;
        try {
            SessionTaste current = get(userId);
            List<String> recentSongs = prependUnique(current.recentSongs(), songId.trim(), MAX_RECENT_SONGS);
            Set<String> artists = RecommendationRankingEngine.parseArtistSet(artistName);
            List<String> recentArtists = prependUniqueAll(current.recentArtists(), artists, MAX_RECENT_ARTISTS);

            Map<String, String> updates = new LinkedHashMap<>();
            updates.put(FIELD_RECENT_SONGS, JSON.writeValueAsString(recentSongs));
            updates.put(FIELD_RECENT_ARTISTS, JSON.writeValueAsString(recentArtists));

            if (ratio >= 0.50 && audio != null && audio.hasAny()) {
                AudioProfile nextDrift = current.audioDrift() == null
                        ? audio
                        : current.audioDrift().blend(audio, AUDIO_DRIFT_ALPHA);
                updates.put(FIELD_AUDIO_DRIFT, JSON.writeValueAsString(nextDrift.toMap()));
            }
            writeFields(userId, updates);
        } catch (Exception e) {
            log.debug("[SESSION-TASTE] Failed to record play for {}: {}", userId, e.getMessage());
        }
    }

    public void recordSkipAsync(String userId, String songId, String artistName, Long positionMs) {
        if (redis == null || isBlankOrAnon(userId) || songId == null || songId.isBlank()) return;
        executor.execute(() -> recordSkip(userId, songId, artistName, positionMs));
    }

    public void recordSkip(String userId, String songId, String artistName, Long positionMs) {
        if (redis == null || isBlankOrAnon(userId) || songId == null || songId.isBlank()) return;
        boolean fastSkip = positionMs == null || positionMs <= 10_000L;
        boolean midSkip = !fastSkip && positionMs <= 30_000L;
        if (!fastSkip && !midSkip) {
            return; // Late skip (> 30s) is not a session mismatch
        }
        try {
            SessionTaste current = get(userId);
            Map<String, String> updates = new LinkedHashMap<>();
            if (fastSkip) {
                List<String> skippedSongs = prependUnique(
                        new ArrayList<>(current.skippedSongs()), songId.trim(), MAX_SKIPPED_SONGS);
                updates.put(FIELD_SKIPPED_SONGS, JSON.writeValueAsString(skippedSongs));
            }
            double penalty = fastSkip ? FAST_SKIP_PENALTY : MID_SKIP_PENALTY;
            Map<String, Double> skippedArtists = bumpArtists(current.skippedArtists(), artistName, penalty);
            if (!skippedArtists.isEmpty()) {
                updates.put(FIELD_SKIPPED_ARTISTS, JSON.writeValueAsString(skippedArtists));
            }
            if (!updates.isEmpty()) {
                writeFields(userId, updates);
            }
        } catch (Exception e) {
            log.debug("[SESSION-TASTE] Failed to record skip for {}: {}", userId, e.getMessage());
        }
    }

    public void recordDislikeAsync(String userId, String songId, String artistName) {
        if (redis == null || isBlankOrAnon(userId) || songId == null || songId.isBlank()) return;
        executor.execute(() -> recordDislike(userId, songId, artistName));
    }

    public void recordDislike(String userId, String songId, String artistName) {
        if (redis == null || isBlankOrAnon(userId) || songId == null || songId.isBlank()) return;
        try {
            SessionTaste current = get(userId);
            List<String> skippedSongs = prependUnique(
                    new ArrayList<>(current.skippedSongs()), songId.trim(), MAX_SKIPPED_SONGS);
            Map<String, Double> skippedArtists = bumpArtists(current.skippedArtists(), artistName, DISLIKE_PENALTY);

            Map<String, String> updates = new LinkedHashMap<>();
            updates.put(FIELD_SKIPPED_SONGS, JSON.writeValueAsString(skippedSongs));
            if (!skippedArtists.isEmpty()) {
                updates.put(FIELD_SKIPPED_ARTISTS, JSON.writeValueAsString(skippedArtists));
            }
            writeFields(userId, updates);
        } catch (Exception e) {
            log.debug("[SESSION-TASTE] Failed to record dislike for {}: {}", userId, e.getMessage());
        }
    }

    private void writeFields(String userId, Map<String, String> updates) {
        String k = key(userId);
        redis.opsForHash().putAll(k, updates);
        redis.expire(k, SESSION_TTL);
    }

    private static Map<String, Double> bumpArtists(Map<String, Double> existing, String artistName, double delta) {
        Map<String, Double> merged = new LinkedHashMap<>();
        if (existing != null) merged.putAll(existing);
        for (String a : RecommendationRankingEngine.parseArtistSet(artistName)) {
            merged.merge(a, delta, Double::sum);
        }
        Map<String, Double> capped = new LinkedHashMap<>();
        merged.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(MAX_SKIPPED_ARTISTS)
                .forEach(e -> capped.put(e.getKey(), Math.round(e.getValue() * 100.0) / 100.0));
        return capped;
    }

    private static List<String> prependUnique(List<String> existing, String item, int limit) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        set.add(item);
        if (existing != null) set.addAll(existing);
        return set.stream().limit(limit).toList();
    }

    private static List<String> prependUniqueAll(List<String> existing, Set<String> items, int limit) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (items != null) set.addAll(items);
        if (existing != null) set.addAll(existing);
        return set.stream().limit(limit).toList();
    }

    private static List<String> readList(Object raw) {
        if (raw == null) return List.of();
        String s = raw.toString();
        if (s.isBlank()) return List.of();
        return JSON.readValue(s, STRING_LIST);
    }

    private static Map<String, Double> readMap(Object raw) {
        if (raw == null) return Map.of();
        String s = raw.toString();
        if (s.isBlank()) return Map.of();
        return JSON.readValue(s, DOUBLE_MAP);
    }

    static String key(String userId) {
        return KEY_PREFIX + userId.trim();
    }

    private static boolean isBlankOrAnon(String userId) {
        return userId == null || userId.isBlank() || "anonymous".equalsIgnoreCase(userId.trim());
    }
}
