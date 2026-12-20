package me.one_org.melody.Lake;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import me.one_org.melody.Recommendation.AudioProfile;
import me.one_org.melody.Recommendation.RecommendationRankingEngine;
import me.oneorg.melody.events.FeedbackAction;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.SongFeedback;

/**
 * Ek user ka "taste" (user_taste table ki ek row):
 * - v1 (V26): genreWeights, recentSongIds, seedSongId, updatedAt
 * - v2 (V30): artistWeights, skippedArtists, dislikedSongIds, audioCentroid
 * Hourly job har ghante naye plays, skips aur dislikes isme jodta hai.
 */
public record UserTaste(
        Map<String, Double> genreWeights,
        List<String> recentSongIds,
        String seedSongId,
        Instant updatedAt,
        Map<String, Double> artistWeights,
        Map<String, Double> skippedArtists,
        List<String> dislikedSongIds,
        Map<String, Double> audioCentroid) {

    /** Backward-compatible 4-arg constructor (v2 fields empty). */
    public UserTaste(Map<String, Double> genreWeights, List<String> recentSongIds, String seedSongId,
                     Instant updatedAt) {
        this(genreWeights, recentSongIds, seedSongId, updatedAt, Map.of(), Map.of(), List.of(), Map.of());
    }

    /** Compact song metadata used by HourlyAggregator when computing user_taste v2. */
    public record SongMeta(String genre, String artistName, AudioProfile audio) {}

    /** Har ghante purane genre/artist weights itne guna: ~3 din me aadhe (0.99^69 ≈ 0.5). */
    static final double HOURLY_DECAY = 0.99;
    /** Har ghante skip penalties jaldi ghat-ti hain: ~4.3 ghante me aadhi (0.85^4.3 ≈ 0.5). */
    static final double SKIP_HOURLY_DECAY = 0.85;
    static final int MAX_GENRES = 20;
    static final int MAX_ARTISTS = 30;
    static final int MAX_SKIPPED_ARTISTS = 20;
    static final int MAX_DISLIKED = 200;
    static final double MIN_WEIGHT = 0.05;
    static final int MAX_RECENT = 50;

    public static UserTaste empty() {
        return new UserTaste(Map.of(), List.of(), null, null, Map.of(), Map.of(), List.of(), Map.of());
    }

    /** Poora suna zyada maayne rakhta hai: 90%+ = 1.5, 50%+ = 1.2, warna 0.6. */
    static double playWeight(double ratio) {
        return ratio >= 0.9 ? 1.5 : ratio >= 0.5 ? 1.2 : 0.6;
    }

    /** Backward-compatible helper: sirf plays aur genre map se update. */
    public UserTaste with(List<PlayEvent> plays, Map<String, String> songGenres, Instant now) {
        Map<String, SongMeta> metas = new LinkedHashMap<>();
        if (songGenres != null) {
            songGenres.forEach((id, g) -> metas.put(id, new SongMeta(g, null, null)));
        }
        return withSignals(plays, List.of(), List.of(), metas, now);
    }

    /**
     * Naye plays, skips aur dislikes jodo (v2 full update).
     * Purane genre/artist weights 0.99/hr aur skippedArtists 0.85/hr se gal jaate hain.
     */
    public UserTaste withSignals(
            List<PlayEvent> plays,
            List<SkipEvent> skips,
            List<SongFeedback> feedbacks,
            Map<String, SongMeta> songMetas,
            Instant now) {

        double hoursElapsed = updatedAt == null ? 0.0
                : Math.max(0.0, Duration.between(updatedAt, now).toMinutes()) / 60.0;
        double decay = updatedAt == null ? 1.0 : Math.pow(HOURLY_DECAY, hoursElapsed);
        double skipDecay = updatedAt == null ? 1.0 : Math.pow(SKIP_HOURLY_DECAY, hoursElapsed);

        Map<String, Double> genres = new LinkedHashMap<>();
        if (genreWeights != null) genreWeights.forEach((g, w) -> genres.put(g, w * decay));

        Map<String, Double> artists = new LinkedHashMap<>();
        if (artistWeights != null) artistWeights.forEach((a, w) -> artists.put(a, w * decay));

        Map<String, Double> skipped = new LinkedHashMap<>();
        if (skippedArtists != null) skippedArtists.forEach((a, w) -> skipped.put(a, w * skipDecay));

        List<PlayEvent> safePlays = plays != null ? plays : List.of();
        List<PlayEvent> newestFirst = new ArrayList<>(safePlays);
        newestFirst.sort(Comparator.comparing((PlayEvent p) -> p.getMeta().getOccurredAt()).reversed());

        Map<String, SongMeta> metas = songMetas != null ? songMetas : Map.of();

        String seed = seedSongId;
        double bestRatio = -1;
        for (PlayEvent p : newestFirst) {
            double ratio = Math.max(0, Math.min(1, p.getListenedRatio()));
            double w = playWeight(ratio);
            SongMeta meta = metas.get(p.getSongId());
            if (meta != null) {
                if (meta.genre() != null) {
                    for (String g : meta.genre().split(",")) {
                        String clean = g.trim();
                        if (!clean.isEmpty()) genres.merge(clean, w, Double::sum);
                    }
                }
                if (meta.artistName() != null) {
                    for (String a : RecommendationRankingEngine.parseArtistSet(meta.artistName())) {
                        artists.merge(a, w, Double::sum);
                    }
                }
            }
            // Newest pehle, isliye barabari pe naya gaana seed banta hai
            if (ratio > bestRatio) {
                bestRatio = ratio;
                seed = p.getSongId();
            }
        }

        // Update audio centroid oldest -> newest so latest engaged listens steer the centroid
        AudioProfile centroid = AudioProfile.fromMap(audioCentroid);
        List<PlayEvent> oldestFirst = new ArrayList<>(newestFirst);
        java.util.Collections.reverse(oldestFirst);
        for (PlayEvent p : oldestFirst) {
            double ratio = Math.max(0, Math.min(1, p.getListenedRatio()));
            if (ratio < 0.25) continue;
            SongMeta meta = metas.get(p.getSongId());
            if (meta == null || meta.audio() == null || !meta.audio().hasAny()) continue;
            double w = playWeight(ratio);
            double alpha = Math.min(0.35, Math.max(0.12, w / (w + 3.0)));
            centroid = centroid == null ? meta.audio() : centroid.blend(meta.audio(), alpha);
        }

        // Skips penalize artists temporarily (only fast/mid skips <= 30s)
        if (skips != null) {
            for (SkipEvent s : skips) {
                Long pos = s.getPositionMs();
                double penalty = (pos == null || pos <= 10_000L) ? 1.0 : (pos <= 30_000L ? 0.4 : 0.0);
                if (penalty <= 0.0) continue;
                SongMeta meta = metas.get(s.getSongId());
                if (meta != null && meta.artistName() != null) {
                    for (String a : RecommendationRankingEngine.parseArtistSet(meta.artistName())) {
                        skipped.merge(a, penalty, Double::sum);
                    }
                }
            }
        }

        // Dislikes hard-suppress songs and add a moderate temporary artist penalty
        LinkedHashSet<String> disliked = new LinkedHashSet<>();
        if (feedbacks != null) {
            List<SongFeedback> sortedFeedback = new ArrayList<>(feedbacks);
            sortedFeedback.sort(Comparator.comparing((SongFeedback f) -> f.getMeta().getOccurredAt()).reversed());
            for (SongFeedback f : sortedFeedback) {
                if (f.getAction() == FeedbackAction.DISLIKE && f.getSongId() != null) {
                    disliked.add(f.getSongId());
                    SongMeta meta = metas.get(f.getSongId());
                    if (meta != null && meta.artistName() != null) {
                        for (String a : RecommendationRankingEngine.parseArtistSet(meta.artistName())) {
                            skipped.merge(a, 0.8, Double::sum);
                        }
                    }
                }
            }
        }
        if (dislikedSongIds != null) disliked.addAll(dislikedSongIds);
        List<String> dislikedList = disliked.stream().limit(MAX_DISLIKED).toList();

        LinkedHashSet<String> recent = new LinkedHashSet<>();
        newestFirst.forEach(p -> recent.add(p.getSongId()));
        if (recentSongIds != null) recent.addAll(recentSongIds);
        List<String> recentList = recent.stream().limit(MAX_RECENT).toList();

        return new UserTaste(
                pruneAndRound(genres, MAX_GENRES),
                recentList,
                seed,
                now,
                pruneAndRound(artists, MAX_ARTISTS),
                pruneAndRound(skipped, MAX_SKIPPED_ARTISTS),
                dislikedList,
                centroid == null ? Map.of() : centroid.toMap());
    }

    private static Map<String, Double> pruneAndRound(Map<String, Double> weights, int maxSize) {
        Map<String, Double> top = new LinkedHashMap<>();
        weights.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_WEIGHT)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(maxSize)
                .forEach(e -> top.put(e.getKey(), Math.round(e.getValue() * 1000.0) / 1000.0));
        return top;
    }

    /** Sabse bhaari genres, bade se chhote. */
    public List<String> topGenres(int n) {
        if (genreWeights == null || genreWeights.isEmpty()) return List.of();
        return genreWeights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(n).map(Map.Entry::getKey).toList();
    }

    /** Sabse pasandida artists (normalized lowercase keys), bade se chhote. */
    public List<String> topArtists(int n) {
        if (artistWeights == null || artistWeights.isEmpty()) return List.of();
        return artistWeights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(n).map(Map.Entry::getKey).toList();
    }

    /** Audio centroid as AudioProfile (null if empty). */
    public AudioProfile centroidProfile() {
        return AudioProfile.fromMap(audioCentroid);
    }

    /** Disliked songs as a quick lookup Set. */
    public Set<String> dislikedSongSet() {
        if (dislikedSongIds == null || dislikedSongIds.isEmpty()) return Set.of();
        return new LinkedHashSet<>(dislikedSongIds);
    }
}
