package me.one_org.melody.Activity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.avro.specific.SpecificRecord;

import me.oneorg.melody.events.ArtistFollowChanged;
import me.oneorg.melody.events.FavouriteChanged;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.PlaylistSongChanged;
import me.oneorg.melody.events.QueueChange;
import me.oneorg.melody.events.SearchAction;
import me.oneorg.melody.events.SearchInteraction;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.SongFeedback;

/**
 * activity.v1 ke events ke ek batch ka Recombee aur Algolia ke liye kya matlab hai (pehle streams/ ka sync). Pure (koi bahar ki call nahi), to
 * bina dono services ke test ho sakta hai. Ratings core API ke Recombee.java jaise hi hain.
 */
public final class SyncPlan {

    /** Recombee ko bhejne wali ek rating. */
    public record Rating(String userId, String itemId, double rating) {}
    /** Recombee detail view. */
    public record DetailView(String userId, String itemId) {}
    /** Recombee bookmark jodna/hatana. */
    public record Bookmark(String userId, String itemId, boolean add) {}

    public final List<Rating> ratings = new ArrayList<>();
    public final List<DetailView> detailViews = new ArrayList<>();
    public final List<Bookmark> bookmarks = new ArrayList<>();
    /** Har object id ka Algolia searchCount kitna badhana hai. */
    public final Map<String, Long> searchCounts = new LinkedHashMap<>();
    /** Jin songs ka total_streams badla; naye totals Postgres se padhte hain. */
    public final Set<String> streamedSongs = new LinkedHashSet<>();

    /**
     * Context-aware play reward (clamped to Recombee's [-1.0, 1.0] scale):
     * - Replay (>= 1.2x)      -> +1.0
     * - Completion (>= 0.90)  -> +0.9
     * - Majority (>= 0.50)    -> +0.6
     * - Partial (>= 0.25)     -> +0.3
     * - Short non-skip exit   ->  0.0  (interrupted != dislike)
     */
    public static double playRating(double ratio) {
        if (ratio >= 1.20) return 1.0;
        if (ratio >= 0.90) return 0.9;
        if (ratio >= 0.50) return 0.6;
        if (ratio >= 0.25) return 0.3;
        return 0.0;
    }

    /**
     * Continuous skip reward based on how far into the song the user skipped:
     * - Fast skip (<= 10s or unknown) -> -1.0 (strong mismatch)
     * - Mid skip (10s - 30s)          -> -0.5 (mild mismatch)
     * - Outro skip (>= 85%)           -> +0.6 (basically a completion)
     * - Late skip (> 30s, < 85%)      -> +0.1 to +0.3 (enjoyed a good chunk)
     */
    public static double skipRating(Long positionMs, Long durationMs) {
        if (positionMs == null || positionMs <= 10_000L) return -1.0;
        if (durationMs != null && durationMs > 0) {
            double ratio = (double) positionMs / durationMs;
            if (ratio >= 0.85) return 0.6;
            if (positionMs <= 30_000L) return -0.5;
            double scaled = 0.1 + 0.2 * Math.min(1.0, Math.max(0.0, (ratio - 0.15) / 0.70));
            return Math.round(scaled * 100.0) / 100.0;
        }
        return positionMs <= 30_000L ? -0.5 : 0.15;
    }

    /** Events ki list se plan banao. */
    public static SyncPlan of(List<SpecificRecord> events) {
        SyncPlan plan = new SyncPlan();
        for (SpecificRecord event : events) plan.add(event);
        return plan;
    }

    /** Ek event ko plan me jodo (type ke hisaab se rating / bookmark / searchCount / streams). */
    void add(SpecificRecord event) {
        switch (event) {
            case PlayEvent e -> {
                ratings.add(new Rating(e.getUserId(), e.getSongId(), playRating(e.getListenedRatio())));
                if (QualifiedStream.qualifies(e.getListenedRatio(), e.getDurationMs())) streamedSongs.add(e.getSongId());
            }
            case SkipEvent e -> ratings.add(new Rating(e.getUserId(), e.getSongId(), skipRating(e.getPositionMs(), null)));
            case SearchInteraction e -> {
                searchCounts.merge(e.getEntityId(), 1L, Long::sum);
                boolean songPlay = e.getAction() == SearchAction.PLAY || "SONG".equalsIgnoreCase(e.getEntityType());
                if (e.getUserId() != null && songPlay) detailViews.add(new DetailView(e.getUserId(), e.getEntityId()));
            }
            case QueueChange e -> {
                switch (e.getAction()) {
                    case ADD -> bookmarks.add(new Bookmark(e.getUserId(), e.getSongId(), true));
                    case REMOVE -> {
                        bookmarks.add(new Bookmark(e.getUserId(), e.getSongId(), false));
                        ratings.add(new Rating(e.getUserId(), e.getSongId(), -0.4));
                    }
                }
            }
            case SongFeedback e -> ratings.add(new Rating(e.getUserId(), e.getSongId(),
                    switch (e.getAction()) { case DISLIKE -> -1.0; case SHARE -> 0.8; }));
            case FavouriteChanged e -> ratings.add(new Rating(e.getUserId(), e.getSongId(), e.getAdded() ? 1.0 : -0.5));
            case PlaylistSongChanged e -> ratings.add(new Rating(e.getUserId(), e.getSongId(), e.getAdded() ? 0.9 : -0.4));
            case ArtistFollowChanged e -> ratings.add(new Rating(e.getUserId(), e.getArtistId(), e.getFollowed() ? 1.0 : -0.5));
            default -> { }
        }
    }

    /** Plan me kuch bhejna hai? */
    public boolean isEmpty() {
        return ratings.isEmpty() && detailViews.isEmpty() && bookmarks.isEmpty()
                && searchCounts.isEmpty() && streamedSongs.isEmpty();
    }
}
