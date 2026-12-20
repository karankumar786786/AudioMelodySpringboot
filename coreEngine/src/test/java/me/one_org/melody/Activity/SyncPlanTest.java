package me.one_org.melody.Activity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import me.oneorg.melody.events.ArtistFollowChanged;
import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.EventMeta;
import me.oneorg.melody.events.FavouriteChanged;
import me.oneorg.melody.events.FeedbackAction;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.PlaylistSongChanged;
import me.oneorg.melody.events.QueueAction;
import me.oneorg.melody.events.QueueChange;
import me.oneorg.melody.events.SearchAction;
import me.oneorg.melody.events.SearchInteraction;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.SongFeedback;

/**
 * Unit test: SyncPlan reward shaping and Recombee/Algolia signal mapping.
 */
class SyncPlanTest {

    private final EventMeta meta = EventIds.meta(EventIds.newId(), Instant.now(), Instant.now(), "t");

    @Test
    void mapsEventsWithContextAwareRewards() {
        SyncPlan plan = SyncPlan.of(List.of(
                PlayEvent.newBuilder().setMeta(meta).setUserId("u").setSongId("s1").setListenedRatio(0.95).setDurationMs(200_000L).build(),
                PlayEvent.newBuilder().setMeta(meta).setUserId("u").setSongId("s2").setListenedRatio(0.1).setDurationMs(200_000L).build(),
                SkipEvent.newBuilder().setMeta(meta).setUserId("u").setSongId("s-fast-skip").setPositionMs(5_000L).build(),
                SkipEvent.newBuilder().setMeta(meta).setUserId("u").setSongId("s-mid-skip").setPositionMs(20_000L).build(),
                QueueChange.newBuilder().setMeta(meta).setUserId("u").setSongId("s3").setAction(QueueAction.REMOVE).build(),
                SearchInteraction.newBuilder().setMeta(meta).setUserId(null).setAction(SearchAction.CLICK).setEntityType("ARTIST").setEntityId("a1").build(),
                SearchInteraction.newBuilder().setMeta(meta).setUserId(null).setAction(SearchAction.CLICK).setEntityType("ARTIST").setEntityId("a1").build()));

        assertThat(plan.ratings).contains(
                new SyncPlan.Rating("u", "s1", 0.9),
                new SyncPlan.Rating("u", "s2", 0.0),
                new SyncPlan.Rating("u", "s-fast-skip", -1.0),
                new SyncPlan.Rating("u", "s-mid-skip", -0.5),
                new SyncPlan.Rating("u", "s3", -0.4));
        assertThat(plan.bookmarks).containsExactly(new SyncPlan.Bookmark("u", "s3", false));
        assertThat(plan.searchCounts).containsEntry("a1", 2L);
        assertThat(plan.detailViews).isEmpty();
        assertThat(plan.streamedSongs).containsExactly("s1");
    }

    @Test
    void skipRatingReflectsListeningProgress() {
        assertThat(SyncPlan.skipRating(null, 200_000L)).isEqualTo(-1.0);
        assertThat(SyncPlan.skipRating(8_000L, 200_000L)).isEqualTo(-1.0);
        assertThat(SyncPlan.skipRating(20_000L, 200_000L)).isEqualTo(-0.5);
        assertThat(SyncPlan.skipRating(120_000L, 200_000L)).isBetween(0.1, 0.3);
        assertThat(SyncPlan.skipRating(180_000L, 200_000L)).isEqualTo(0.6);
    }

    @Test
    void playRatingRewardsReplaysAndStopsPenalizingShortNonSkipExits() {
        assertThat(SyncPlan.playRating(1.5)).isEqualTo(1.0);
        assertThat(SyncPlan.playRating(0.92)).isEqualTo(0.9);
        assertThat(SyncPlan.playRating(0.60)).isEqualTo(0.6);
        assertThat(SyncPlan.playRating(0.30)).isEqualTo(0.3);
        assertThat(SyncPlan.playRating(0.10)).isEqualTo(0.0);
    }

    @Test
    void feedbackPlaylistFavouriteFollowAndLateSkipNullDurationMapAccurately() {
        SyncPlan plan = SyncPlan.of(List.of(
                SkipEvent.newBuilder().setMeta(meta).setUserId("u").setSongId("s-late").setPositionMs(45_000L).build(),
                SongFeedback.newBuilder().setMeta(meta).setUserId("u").setSongId("s-share").setAction(FeedbackAction.SHARE).build(),
                SongFeedback.newBuilder().setMeta(meta).setUserId("u").setSongId("s-dislike").setAction(FeedbackAction.DISLIKE).build(),
                PlaylistSongChanged.newBuilder().setMeta(meta).setUserId("u").setPlaylistId("p1").setSongId("s-pl-add").setAdded(true).build(),
                PlaylistSongChanged.newBuilder().setMeta(meta).setUserId("u").setPlaylistId("p1").setSongId("s-pl-rem").setAdded(false).build(),
                FavouriteChanged.newBuilder().setMeta(meta).setUserId("u").setSongId("s-fav-add").setAdded(true).build(),
                FavouriteChanged.newBuilder().setMeta(meta).setUserId("u").setSongId("s-fav-rem").setAdded(false).build(),
                ArtistFollowChanged.newBuilder().setMeta(meta).setUserId("u").setArtistId("a-follow").setFollowed(true).build(),
                ArtistFollowChanged.newBuilder().setMeta(meta).setUserId("u").setArtistId("a-unfollow").setFollowed(false).build()));

        assertThat(plan.ratings).contains(
                new SyncPlan.Rating("u", "s-late", 0.15),
                new SyncPlan.Rating("u", "s-share", 0.8),
                new SyncPlan.Rating("u", "s-dislike", -1.0),
                new SyncPlan.Rating("u", "s-pl-add", 0.9),
                new SyncPlan.Rating("u", "s-pl-rem", -0.4),
                new SyncPlan.Rating("u", "s-fav-add", 1.0),
                new SyncPlan.Rating("u", "s-fav-rem", -0.5),
                new SyncPlan.Rating("u", "a-follow", 1.0),
                new SyncPlan.Rating("u", "a-unfollow", -0.5));
    }
}
