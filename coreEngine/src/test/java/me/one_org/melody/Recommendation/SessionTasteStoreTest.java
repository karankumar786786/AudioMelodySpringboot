package me.one_org.melody.Recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

class SessionTasteStoreTest {

    private StringRedisTemplate redis;
    private HashOperations<String, Object, Object> hashOps;
    private Map<String, Map<Object, Object>> backing;
    private SessionTasteStore store;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        hashOps = mock(HashOperations.class);
        backing = new HashMap<>();
        when(redis.opsForHash()).thenReturn(hashOps);
        when(hashOps.entries(any())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            return new HashMap<>(backing.getOrDefault(k, Map.of()));
        });
        doAnswer(inv -> {
            String k = inv.getArgument(0);
            Map<Object, Object> vals = inv.getArgument(1);
            backing.computeIfAbsent(k, __ -> new HashMap<>()).putAll(vals);
            return null;
        }).when(hashOps).putAll(any(), anyMap());
        store = new SessionTasteStore(redis, Runnable::run);
    }

    @Test
    void recordPlayTracksRecentSongsArtistsAndBlendsAudioDriftForEngagedPlays() {
        AudioProfile first = new AudioProfile(100.0, 0.4, 0.5, 0.6);
        AudioProfile second = new AudioProfile(140.0, 0.8, 0.9, 0.8);
        AudioProfile shortClick = new AudioProfile(180.0, 0.99, 0.99, 0.99);

        store.recordPlay("u1", "s1", "Arijit Singh, Shreya Ghoshal", 0.90, first);
        store.recordPlay("u1", "s2", "Atif Aslam", 0.80, second);
        store.recordPlay("u1", "s3", "KK", 0.15, shortClick); // too short -> must not shift drift

        SessionTasteStore.SessionTaste session = store.get("u1");
        assertThat(session.recentSongs()).containsExactly("s3", "s2", "s1");
        assertThat(session.recentArtists()).containsExactly("kk", "atif aslam", "arijit singh", "shreya ghoshal");
        // alpha = 0.45: 100 * 0.55 + 140 * 0.45 = 118.0
        assertThat(session.audioDrift().tempo()).isCloseTo(118.0, within(0.01));
        assertThat(session.audioDrift().energy()).isCloseTo(0.58, within(0.01));
        verify(redis, org.mockito.Mockito.atLeastOnce()).expire(eq("rec:session:u1"), eq(SessionTasteStore.SESSION_TTL));
    }

    @Test
    void recordSkipDistinguishesFastMidAndLateSkips() {
        store.recordSkip("u1", "fast-1", "Artist Fast", 5_000L);
        store.recordSkip("u1", "mid-1", "Artist Mid", 20_000L);
        store.recordSkip("u1", "late-1", "Artist Late", 95_000L);

        SessionTasteStore.SessionTaste session = store.get("u1");
        assertThat(session.skippedSongs()).containsExactly("fast-1");
        assertThat(session.skippedArtists()).containsEntry("artist fast", 1.0)
                .containsEntry("artist mid", 0.4)
                .doesNotContainKey("artist late");
    }

    @Test
    void recordDislikeHardSuppressesSongAndPenalizesCollaborators() {
        store.recordDislike("u1", "bad-1", "Artist A & Artist B");

        SessionTasteStore.SessionTaste session = store.get("u1");
        assertThat(session.skippedSongs()).containsExactly("bad-1");
        assertThat(session.skippedArtists())
                .containsEntry("artist a", 1.5)
                .containsEntry("artist b", 1.5);
    }

    @Test
    void degradesSafelyWhenRedisMissingOrThrows() {
        SessionTasteStore noRedis = new SessionTasteStore(null, Runnable::run);
        assertThat(noRedis.get("u1").isEmpty()).isTrue();
        noRedis.recordPlay("u1", "s1", "A", 1.0, new AudioProfile(120.0, 0.7, 0.6, 0.7));
        noRedis.recordSkip("u1", "s1", "A", 2_000L);
        noRedis.recordDislike("u1", "s1", "A");

        when(hashOps.entries(any())).thenThrow(new RuntimeException("Redis down"));
        assertThat(store.get("u1").isEmpty()).isTrue();
        store.recordPlay("u1", "s1", "A", 1.0, null);
    }

    @Test
    void enforcesCapsAndIgnoresLateSkipsAndAnonymousUsers() {
        store.recordPlay("anonymous", "s1", "Anon Artist", 1.0, null);
        store.recordSkip("   ", "s1", "Blank Artist", 1_000L);
        store.recordSkip("u2", "late-1", "Late Artist", 45_000L);
        org.mockito.Mockito.verifyNoInteractions(hashOps);

        for (int i = 0; i < 35; i++) {
            store.recordPlay("u2", "song-" + i, "Artist " + i, 0.8, null);
        }
        for (int i = 0; i < 35; i++) {
            store.recordSkip("u2", "sk-" + i, "SkipArtist " + i, 2_000L);
        }

        SessionTasteStore.SessionTaste session = store.get("u2");
        assertThat(session.recentSongs()).hasSize(SessionTasteStore.MAX_RECENT_SONGS).startsWith("song-34");
        assertThat(session.recentArtists()).hasSize(SessionTasteStore.MAX_RECENT_ARTISTS).startsWith("artist 34");
        assertThat(session.skippedArtists()).hasSize(SessionTasteStore.MAX_SKIPPED_ARTISTS);
        assertThat(session.skippedSongs()).hasSize(SessionTasteStore.MAX_SKIPPED_SONGS).contains("sk-34");
    }
}
