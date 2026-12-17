package me.one_org.melody.Lake;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import me.oneorg.melody.events.PlayEvent;

/**
 * Ek user ka "taste" (user_taste table ki ek row): kaunse genres haal me sune, kaunse gaane haal me sune, aur
 * sabse poora suna haal ka gaana (vibe seed). user_history padhne ki jagah recommendations aur mood radio
 * isse padhte hain. Hourly job har ghante naye plays isme jodta hai.
 */
public record UserTaste(Map<String, Double> genreWeights, List<String> recentSongIds, String seedSongId,
                        Instant updatedAt) {

    /** Har ghante purane weights itne guna: ~3 din me aadhe (0.99^69 ≈ 0.5). */
    static final double HOURLY_DECAY = 0.99;
    static final int MAX_GENRES = 20;
    static final double MIN_WEIGHT = 0.05;
    static final int MAX_RECENT = 50;

    public static UserTaste empty() {
        return new UserTaste(Map.of(), List.of(), null, null);
    }

    /** Poora suna zyada maayne rakhta hai: 90%+ = 1.5, 50%+ = 1.2, warna 0.6 (pehle RecommendationApiService me tha). */
    static double playWeight(double ratio) {
        return ratio >= 0.9 ? 1.5 : ratio >= 0.5 ? 1.2 : 0.6;
    }

    /**
     * Naye plays jodo. plays kisi bhi order me; songGenres = song id -> "Pop, Rock" jaisa genre text.
     * Purane weights updatedAt se ab tak ke ghanton ke hisaab se gal jaate hain.
     */
    public UserTaste with(List<PlayEvent> plays, Map<String, String> songGenres, Instant now) {
        double decay = updatedAt == null ? 1.0
                : Math.pow(HOURLY_DECAY, Math.max(0, Duration.between(updatedAt, now).toMinutes()) / 60.0);
        Map<String, Double> weights = new LinkedHashMap<>();
        genreWeights.forEach((g, w) -> weights.put(g, w * decay));

        List<PlayEvent> newestFirst = new ArrayList<>(plays);
        newestFirst.sort(Comparator.comparing((PlayEvent p) -> p.getMeta().getOccurredAt()).reversed());

        String seed = seedSongId;
        double bestRatio = -1;
        for (PlayEvent p : newestFirst) {
            double ratio = Math.max(0, Math.min(1, p.getListenedRatio()));
            String genres = songGenres.get(p.getSongId());
            if (genres != null) {
                for (String g : genres.split(",")) {
                    String clean = g.trim();
                    if (!clean.isEmpty()) weights.merge(clean, playWeight(ratio), Double::sum);
                }
            }
            // Newest pehle, isliye barabari pe naya gaana seed banta hai
            if (ratio > bestRatio) {
                bestRatio = ratio;
                seed = p.getSongId();
            }
        }

        Map<String, Double> top = new LinkedHashMap<>();
        weights.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_WEIGHT)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(MAX_GENRES)
                .forEach(e -> top.put(e.getKey(), Math.round(e.getValue() * 1000) / 1000.0));

        LinkedHashSet<String> recent = new LinkedHashSet<>();
        newestFirst.forEach(p -> recent.add(p.getSongId()));
        recent.addAll(recentSongIds);
        List<String> recentList = recent.stream().limit(MAX_RECENT).toList();

        return new UserTaste(top, recentList, seed, now);
    }

    /** Sabse bhaari genres, bade se chhote. */
    public List<String> topGenres(int n) {
        return genreWeights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(n).map(Map.Entry::getKey).toList();
    }
}
