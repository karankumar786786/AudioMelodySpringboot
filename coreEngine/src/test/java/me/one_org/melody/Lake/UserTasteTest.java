package me.one_org.melody.Lake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.PlayEvent;

class UserTasteTest {

    static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

    static PlayEvent play(String song, double ratio, Instant at) {
        return PlayEvent.newBuilder().setMeta(EventIds.meta(song + at, at, at, "web"))
                .setUserId("u1").setSongId(song).setListenedRatio(ratio).build();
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
}
