package me.one_org.melody.Lake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import me.one_org.melody.Recommendation.AudioProfile;
import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.FeedbackAction;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.SongFeedback;

class UserTasteTest {

    static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

    static PlayEvent play(String song, double ratio, Instant at) {
        return PlayEvent.newBuilder().setMeta(EventIds.meta(song + at, at, at, "web"))
                .setUserId("u1").setSongId(song).setListenedRatio(ratio).build();
    }

    static SkipEvent skip(String song, Long positionMs, Instant at) {
        return SkipEvent.newBuilder().setMeta(EventIds.meta("sk-" + song + at, at, at, "web"))
                .setUserId("u1").setSongId(song).setPositionMs(positionMs).build();
    }

    static SongFeedback dislike(String song, Instant at) {
        return SongFeedback.newBuilder().setMeta(EventIds.meta("fb-" + song + at, at, at, "web"))
                .setUserId("u1").setSongId(song).setAction(FeedbackAction.DISLIKE).build();
    }

    @Test
    void playsAddWeightBySplitGenreAndPickTheMostFinishedSongAsSeed() {
        UserTaste t = UserTaste.empty().with(List.of(
                play("a", 0.95, NOW.minusSeconds(60)),
                play("b", 0.30, NOW.minusSeconds(30))),
                Map.of("a", "Pop, Rock", "b", "Pop"), NOW);

        assertThat(t.genreWeights()).containsEntry("Pop", 2.1).containsEntry("Rock", 1.5);
        assertThat(t.topGenres(1)).containsExactly("Pop");
        assertThat(t.seedSongId()).isEqualTo("a");
        assertThat(t.recentSongIds()).containsExactly("b", "a");
    }

    @Test
    void oldWeightsDecayByTheHoursSinceTheLastUpdate() {
        UserTaste old = new UserTaste(Map.of("Jazz", 10.0), List.of(), null, NOW.minus(Duration.ofHours(69)));
        UserTaste t = old.with(List.of(), Map.of(), NOW);
        assertThat(t.genreWeights().get("Jazz")).isCloseTo(5.0, within(0.01));
    }

    @Test
    void recentIsNewestFirstWithoutRepeatsAndCappedAt50() {
        List<String> before = IntStream.range(0, 50).mapToObj(i -> "old" + i).toList();
        UserTaste old = new UserTaste(Map.of(), before, "old0", NOW.minusSeconds(3600));
        UserTaste t = old.with(List.of(play("new", 0.5, NOW), play("old3", 0.5, NOW.minusSeconds(5))), Map.of(), NOW);

        assertThat(t.recentSongIds()).hasSize(50).startsWith("new", "old3", "old0", "old1", "old2", "old4");
    }

    @Test
    void withSignalsPopulatesArtistWeightsSkippedArtistsDislikesAndAudioCentroid() {
        Map<String, UserTaste.SongMeta> metas = Map.of(
                "s1", new UserTaste.SongMeta("Pop", "Arijit Singh, Shreya Ghoshal",
                        new AudioProfile(100.0, 0.4, 0.5, 0.6, 0.7, 0.0, 0.1, 0.04, -8.0, 2, 0)),
                "s2", new UserTaste.SongMeta("Rock", "Atif Aslam",
                        new AudioProfile(140.0, 0.8, 0.9, 0.8, 0.1, 0.0, 0.2, 0.05, -4.0, 7, 1)),
                "skipFast", new UserTaste.SongMeta("EDM", "DJ Fast", null),
                "skipMid", new UserTaste.SongMeta("EDM", "DJ Mid", null),
                "skipLate", new UserTaste.SongMeta("EDM", "DJ Late", null),
                "bad", new UserTaste.SongMeta("Rap", "Bad Artist", null));

        UserTaste t = UserTaste.empty().withSignals(
                List.of(play("s1", 0.95, NOW.minusSeconds(60)), play("s2", 0.95, NOW.minusSeconds(30)),
                        play("bad", 0.10, NOW.minusSeconds(10))), // ratio < 0.25 skipped for centroid
                List.of(skip("skipFast", 5_000L, NOW.minusSeconds(20)),
                        skip("skipMid", 20_000L, NOW.minusSeconds(15)),
                        skip("skipLate", 95_000L, NOW.minusSeconds(12))),
                List.of(dislike("bad", NOW.minusSeconds(5))),
                metas,
                NOW);

        assertThat(t.artistWeights())
                .containsEntry("arijit singh", 1.5)
                .containsEntry("shreya ghoshal", 1.5)
                .containsEntry("atif aslam", 1.5);
        assertThat(t.topArtists(3)).containsExactlyInAnyOrder("arijit singh", "shreya ghoshal", "atif aslam");
        assertThat(t.skippedArtists())
                .containsEntry("dj fast", 1.0)
                .containsEntry("dj mid", 0.4)
                .containsEntry("bad artist", 0.8)
                .doesNotContainKey("dj late");
        assertThat(t.dislikedSongIds()).containsExactly("bad");
        assertThat(t.dislikedSongSet()).containsExactly("bad");

        AudioProfile centroid = t.centroidProfile();
        assertThat(centroid).isNotNull();
        // s1 (100) then s2 (140) with alpha = 1.5 / 4.5 = 0.3333 -> 113.33
        assertThat(centroid.tempo()).isCloseTo(113.333, within(0.1));
        assertThat(centroid.acousticness()).isCloseTo(0.5, within(0.05));
    }

    @Test
    void skippedArtistsDecayFasterThanGenreAndArtistWeights() {
        UserTaste old = new UserTaste(
                Map.of("Pop", 10.0), List.of(), null, NOW.minus(Duration.ofHours(5)),
                Map.of("arijit singh", 10.0),
                Map.of("dj fast", 10.0),
                List.of("bad"),
                Map.of());

        UserTaste decayed = old.withSignals(List.of(), List.of(), List.of(), Map.of(), NOW);

        assertThat(decayed.genreWeights().get("Pop")).isGreaterThan(9.4);
        assertThat(decayed.artistWeights().get("arijit singh")).isGreaterThan(9.4);
        assertThat(decayed.skippedArtists().get("dj fast")).isCloseTo(Math.pow(0.85, 5) * 10.0, within(0.05));
        assertThat(decayed.dislikedSongIds()).containsExactly("bad");
    }

    @Test
    void capsDislikedSongsNewestFirstAndPreservesSeedOnSkipOnlyUpdates() {
        List<String> existingDisliked = IntStream.range(0, 200).mapToObj(i -> "old-d-" + i).toList();
        UserTaste existing = new UserTaste(
                Map.of("Pop", 5.0), List.of("recent-1"), "seed-1", NOW.minusSeconds(3600),
                Map.of(), Map.of(), existingDisliked, Map.of());

        UserTaste afterSkipAndDislike = existing.withSignals(
                List.of(),
                List.of(skip("s-sk", 3_000L, NOW)),
                List.of(dislike("new-d", NOW), dislike("old-d-5", NOW.minusSeconds(10))),
                null, // null songMetas must not fail
                NOW);

        assertThat(afterSkipAndDislike.seedSongId()).isEqualTo("seed-1");
        assertThat(afterSkipAndDislike.recentSongIds()).containsExactly("recent-1");
        assertThat(afterSkipAndDislike.dislikedSongIds())
                .hasSize(UserTaste.MAX_DISLIKED)
                .startsWith("new-d", "old-d-5", "old-d-0");
    }
}
