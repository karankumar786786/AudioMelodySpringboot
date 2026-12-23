package me.one_org.melody.Recommendation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Enums.StatusEnum;

/**
 * Thompson Sampling exploration slots (Phase 3).
 *
 * Reserves 1 slot in queues of length 5..9 (inserted at index 3) and 2 slots in queues >= 10
 * (inserted at indices 3 and 7) so niche/under-exposed songs earn real impressions without
 * hurting the opening 3 songs of a listener's queue.
 *
 * Uses a Beta(alpha, beta) posterior per song derived from recent impressions/outcomes
 * (cached in memory for 10 min so serving queues stays fast). Songs with few or zero
 * impressions keep an optimistic weak prior Beta(2, 2) so they naturally get explored.
 */
@Service
@Slf4j
public class ExplorationBanditService {

    static final double PRIOR_ALPHA = 2.0;
    static final double PRIOR_BETA = 2.0;
    static final Duration STATS_CACHE_TTL = Duration.ofMinutes(10);
    static final int[] SLOT_INDICES = {3, 7};

    private final JdbcTemplate jdbc;
    private final Clock clock;

    private volatile Map<String, ItemStats> cachedStats = Map.of();
    private volatile Instant cacheLoadedAt = Instant.EPOCH;

    public record ItemStats(double successes, double failures) {}

    public record BanditInjection(List<SongDto> songs, List<String> sources) {}

    @Autowired
    public ExplorationBanditService(@Autowired(required = false) JdbcTemplate jdbc) {
        this(jdbc, Clock.systemUTC());
    }

    public ExplorationBanditService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Number of exploration slots to inject for a queue of {@code targetCount}. */
    public static int slotCountFor(int targetCount) {
        if (targetCount >= 10) return 2;
        if (targetCount >= 5) return 1;
        return 0;
    }

    /**
     * Injects Thompson Sampling exploration tracks into {@code exploitQueue} while honoring
     * {@code excludedIds}, seed-artist avoidance, and no-duplicate-artist rules.
     */
    public BanditInjection injectExploration(
            Song seedSong,
            List<SongDto> exploitQueue,
            List<Song> candidatePool,
            Set<String> excludedIds,
            int targetCount) {
        return injectExploration(seedSong, exploitQueue, candidatePool, excludedIds, targetCount, ThreadLocalRandom.current());
    }

    BanditInjection injectExploration(
            Song seedSong,
            List<SongDto> exploitQueue,
            List<Song> candidatePool,
            Set<String> excludedIds,
            int targetCount,
            Random rng) {

        int desiredSlots = slotCountFor(targetCount);
        if (desiredSlots == 0 || exploitQueue == null || exploitQueue.isEmpty()) {
            return uniformSources(exploitQueue);
        }

        List<SongDto> eligible = filterEligible(seedSong, exploitQueue, candidatePool, excludedIds);
        if (eligible.isEmpty()) {
            return uniformSources(exploitQueue);
        }

        Map<String, ItemStats> stats = loadStatsCached();
        List<SongDto> rankedExplore = scoreByThompsonSampling(eligible, stats, rng);

        List<SongDto> finalSongs = new ArrayList<>(exploitQueue);
        List<String> finalSources = new ArrayList<>(Collections.nCopies(finalSongs.size(), RecommendationExperiment.SOURCE_MMR));

        Set<String> usedArtists = new HashSet<>();
        for (SongDto s : finalSongs) usedArtists.addAll(RecommendationRankingEngine.parseArtistSet(s.artistName()));

        int injected = 0;
        for (SongDto pick : rankedExplore) {
            if (injected >= desiredSlots) break;
            Set<String> pickArtists = RecommendationRankingEngine.parseArtistSet(pick.artistName());
            // Keep exploration diverse: skip artists already in the queue when possible
            if (!pickArtists.isEmpty() && !Collections.disjoint(usedArtists, pickArtists)) {
                continue;
            }
            int insertAt = Math.min(SLOT_INDICES[injected], finalSongs.size());
            if (finalSongs.size() >= targetCount) {
                finalSongs.set(insertAt, pick);
                finalSources.set(insertAt, RecommendationExperiment.SOURCE_BANDIT);
            } else {
                finalSongs.add(insertAt, pick);
                finalSources.add(insertAt, RecommendationExperiment.SOURCE_BANDIT);
            }
            usedArtists.addAll(pickArtists);
            injected++;
        }

        // Trim defensively if list exceeded targetCount
        if (finalSongs.size() > targetCount) {
            finalSongs = new ArrayList<>(finalSongs.subList(0, targetCount));
            finalSources = new ArrayList<>(finalSources.subList(0, targetCount));
        }
        return new BanditInjection(finalSongs, finalSources);
    }

    private List<SongDto> filterEligible(
            Song seedSong, List<SongDto> exploitQueue, List<Song> candidatePool, Set<String> excludedIds) {
        if (candidatePool == null || candidatePool.isEmpty()) return List.of();
        Set<String> blocked = new HashSet<>();
        if (excludedIds != null) blocked.addAll(excludedIds);
        if (seedSong != null && seedSong.getId() != null) blocked.add(seedSong.getId());
        for (SongDto s : exploitQueue) {
            if (s != null && s.id() != null) blocked.add(s.id());
        }
        Set<String> seedArtists = seedSong != null
                ? RecommendationRankingEngine.parseArtistSet(seedSong.getArtistName())
                : Set.of();

        String seedLang = seedSong != null && seedSong.getLanguage() != null && !seedSong.getLanguage().isBlank()
                ? seedSong.getLanguage()
                : null;
        List<SongDto> sameLangEligible = new ArrayList<>();
        List<SongDto> otherLangEligible = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Song s : candidatePool) {
            if (s == null || s.getId() == null || blocked.contains(s.getId()) || !seen.add(s.getId())) continue;
            if (s.getStatus() != null && s.getStatus() != StatusEnum.ACTIVE) continue;
            Set<String> artists = RecommendationRankingEngine.parseArtistSet(s.getArtistName());
            if (!seedArtists.isEmpty() && !Collections.disjoint(seedArtists, artists)) continue;
            SongDto dto = SongDto.fromEntity(s);
            if (seedLang == null || RecommendationRankingEngine.matchesLanguage(seedLang, s.getLanguage())) {
                sameLangEligible.add(dto);
            } else {
                otherLangEligible.add(dto);
            }
        }
        if (seedLang == null || !sameLangEligible.isEmpty()) {
            return sameLangEligible;
        }
        // Only explore other languages if the queue itself already spilled past the seed language
        boolean queueAlreadyMixed = exploitQueue != null && exploitQueue.stream()
                .anyMatch(s -> s != null && !RecommendationRankingEngine.matchesLanguage(seedLang, s.language()));
        return queueAlreadyMixed ? otherLangEligible : List.of();
    }

    private List<SongDto> scoreByThompsonSampling(List<SongDto> eligible, Map<String, ItemStats> stats, Random rng) {
        record Drawn(SongDto song, double sample) {}
        List<Drawn> drawn = new ArrayList<>(eligible.size());
        for (SongDto s : eligible) {
            ItemStats st = stats.get(s.id());
            double alpha = PRIOR_ALPHA + (st != null ? st.successes() : 0.0);
            double beta = PRIOR_BETA + (st != null ? st.failures() : 0.0);
            // Tiny novelty boost for under-exposed songs (low total streams)
            long streams = s.totalStreams() != null ? s.totalStreams() : 0L;
            if (streams < 10) alpha += 0.5;
            drawn.add(new Drawn(s, sampleBeta(alpha, beta, rng)));
        }
        drawn.sort((a, b) -> Double.compare(b.sample(), a.sample()));
        return drawn.stream().map(Drawn::song).toList();
    }

    /** Samples Beta(alpha, beta) via ratio of two Gamma draws (Marsaglia-Tsang method). */
    static double sampleBeta(double alpha, double beta, Random rng) {
        double x = sampleGamma(Math.max(0.05, alpha), rng);
        double y = sampleGamma(Math.max(0.05, beta), rng);
        double sum = x + y;
        return sum > 0.0 ? x / sum : 0.5;
    }

    private static double sampleGamma(double shape, Random rng) {
        if (shape < 1.0) {
            double u = Math.max(1e-9, rng.nextDouble());
            return sampleGamma(shape + 1.0, rng) * Math.pow(u, 1.0 / shape);
        }
        double d = shape - 1.0 / 3.0;
        double c = 1.0 / Math.sqrt(9.0 * d);
        while (true) {
            double x = rng.nextGaussian();
            double v = 1.0 + c * x;
            if (v <= 0.0) continue;
            v = v * v * v;
            double u = rng.nextDouble();
            if (u < 1.0 - 0.0331 * x * x * x * x) return d * v;
            if (Math.log(Math.max(1e-9, u)) < 0.5 * x * x + d * (1.0 - v + Math.log(v))) return d * v;
        }
    }

    private Map<String, ItemStats> loadStatsCached() {
        if (jdbc == null) return Map.of();
        Instant now = clock.instant();
        if (Duration.between(cacheLoadedAt, now).compareTo(STATS_CACHE_TTL) < 0) {
            return cachedStats;
        }
        try {
            Map<String, ItemStats> loaded = new HashMap<>();
            jdbc.query("""
                    SELECT item_id,
                           COUNT(CASE WHEN action IN ('complete', 'like', 'share')
                                      OR (action = 'play' AND COALESCE(listened_ratio, 0) >= 0.5) THEN 1 END) AS succ,
                           COUNT(CASE WHEN (action = 'skip' AND COALESCE(skipped_at_ms, 0) <= 10000)
                                      OR action = 'dislike' THEN 1 END) AS fail
                    FROM recommendation_outcomes
                    WHERE occurred_at >= now() - INTERVAL '30 days'
                    GROUP BY item_id
                    """, rs -> {
                loaded.put(rs.getString(1), new ItemStats(rs.getDouble(2), rs.getDouble(3)));
            });
            cachedStats = loaded;
            cacheLoadedAt = now;
            return loaded;
        } catch (Exception e) {
            log.debug("[BANDIT] Stats load skipped: {}", e.getMessage());
            cacheLoadedAt = now;
            return cachedStats;
        }
    }

    private static BanditInjection uniformSources(List<SongDto> songs) {
        if (songs == null || songs.isEmpty()) return new BanditInjection(List.of(), List.of());
        return new BanditInjection(songs, Collections.nCopies(songs.size(), RecommendationExperiment.SOURCE_MMR));
    }
}
