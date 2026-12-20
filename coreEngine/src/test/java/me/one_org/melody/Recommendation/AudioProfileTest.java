package me.one_org.melody.Recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Map;

import org.junit.jupiter.api.Test;

import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;

class AudioProfileTest {

    @Test
    void supportsAll11FeaturesAndBackwardCompatible4ArgConstructor() {
        AudioProfile four = new AudioProfile(120.0, 0.8, 0.6, 0.7);
        assertThat(four.hasAny()).isTrue();
        assertThat(four.hasExtended()).isFalse();
        assertThat(AudioProfile.PROPERTY_NAMES).hasSize(11);

        AudioProfile eleven = new AudioProfile(
                124.0, 0.78, 0.62, 0.74,
                0.15, 0.02, 0.12, 0.06, -5.5, 9, 1);
        assertThat(eleven.hasExtended()).isTrue();

        Map<String, Double> map = eleven.toMap();
        assertThat(map).hasSize(11);
        assertThat(AudioProfile.fromMap(map)).isEqualTo(eleven);
    }

    @Test
    void buildsFromSongEntityDtoAndRecombeeValues() {
        Song song = Song.builder()
                .id("s1").title("T").artistName("A").duration(200)
                .songKey("k").imageKey("i").isFeatured(false)
                .language("Hindi").genre("Bollywood").album("Alb").lrclibId("0")
                .tempo(110.0).energy(0.6).valence(0.5).danceability(0.7)
                .acousticness(0.35).instrumentalness(0.01).liveness(0.18)
                .speechiness(0.04).loudness(-7.2).key(7).mode(0)
                .build();

        AudioProfile fromEntity = AudioProfile.of(song);
        AudioProfile fromDto = AudioProfile.of(SongDto.fromEntity(song));
        AudioProfile fromValues = AudioProfile.fromValues(Map.ofEntries(
                Map.entry("tempo", 110.0), Map.entry("energy", 0.6), Map.entry("valence", 0.5),
                Map.entry("danceability", 0.7), Map.entry("acousticness", 0.35),
                Map.entry("instrumentalness", 0.01), Map.entry("liveness", 0.18),
                Map.entry("speechiness", 0.04), Map.entry("loudness", -7.2),
                Map.entry("key", 7), Map.entry("mode", 0)));

        assertThat(fromEntity).isEqualTo(fromDto).isEqualTo(fromValues);
    }

    @Test
    void blendComputesEmaAcrossKnownDimensionsAndPreservesNulls() {
        AudioProfile base = new AudioProfile(100.0, 0.4, 0.5, 0.6, 0.8, null, null, null, -10.0, 2, 0);
        AudioProfile incoming = new AudioProfile(140.0, 0.8, 0.9, null, 0.4, 0.3, null, null, -6.0, 9, 1);

        AudioProfile blended = base.blend(incoming, 0.5);

        assertThat(blended.tempo()).isCloseTo(120.0, within(0.001));
        assertThat(blended.energy()).isCloseTo(0.6, within(0.001));
        assertThat(blended.valence()).isCloseTo(0.7, within(0.001));
        assertThat(blended.danceability()).isEqualTo(0.6); // incoming null preserves base
        assertThat(blended.acousticness()).isCloseTo(0.6, within(0.001));
        assertThat(blended.instrumentalness()).isEqualTo(0.3); // base null adopts incoming
        assertThat(blended.loudness()).isCloseTo(-8.0, within(0.001));
        assertThat(blended.key()).isEqualTo(9);
        assertThat(blended.mode()).isEqualTo(1);
    }

    @Test
    void returnsNullOrFalseForEmptyInputs() {
        AudioProfile empty = new AudioProfile(null, null, null, null);
        assertThat(empty.hasAny()).isFalse();
        assertThat(empty.hasExtended()).isFalse();
        assertThat(AudioProfile.of((Song) null)).isNull();
        assertThat(AudioProfile.of((SongDto) null)).isNull();
        assertThat(AudioProfile.of(Song.builder().id("empty").build())).isNull();
        assertThat(AudioProfile.fromMap(Map.of())).isNull();
        assertThat(AudioProfile.fromMap(null)).isNull();
        assertThat(AudioProfile.fromValues(Map.of())).isNull();
        assertThat(AudioProfile.fromValues(null)).isNull();
    }
}
