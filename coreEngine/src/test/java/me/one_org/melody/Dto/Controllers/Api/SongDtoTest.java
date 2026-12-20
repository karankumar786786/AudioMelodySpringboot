package me.one_org.melody.Dto.Controllers.Api;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import me.one_org.melody.Entity.Song;
import me.one_org.melody.Entity.SongMetadata;
import me.one_org.melody.Enums.StatusEnum;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test: SongDto ko akele check karta hai (asli objects ke saath, bina database ke).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
class SongDtoTest {

    @Test
    @DisplayName("Should return null DTO when source entity is null")
    void shouldReturnNullWhenEntityIsNull() {
        assertThat(SongDto.fromEntity(null)).isNull();
    }

    @Test
    @DisplayName("Should default totalStreams to 0 when SongMetadata is null")
    void shouldDefaultStreamsToZeroWhenMetadataMissing() {
        Song song = Song.builder()
                .id("song-1")
                .title("Test Song")
                .artistName("Test Artist")
                .duration(200)
                .songKey("song/key")
                .imageKey("image/key")
                .isFeatured(false)
                .language("Hindi")
                .genre("Pop")
                .album("Album A")
                .lrclibId("lrc-1")
                .status(StatusEnum.ACTIVE)
                .songMetadata(null)
                .createdAt(LocalDateTime.now())
                .build();

        SongDto dto = SongDto.fromEntity(song);

        assertThat(dto).isNotNull();
        assertThat(dto.id()).isEqualTo("song-1");
        assertThat(dto.totalStreams()).isEqualTo(0L);
    }

    @Test
    @DisplayName("Should extract totalStreams from SongMetadata")
    void shouldExtractTotalStreamsFromMetadata() {
        SongMetadata metadata = SongMetadata.builder()
                .id("meta-1")
                .totalStreams(7420L)
                .build();

        Song song = Song.builder()
                .id("song-2")
                .title("Hit Track")
                .artistName("Star Artist")
                .duration(180)
                .songKey("song/key2")
                .imageKey("image/key2")
                .isFeatured(true)
                .language("English")
                .genre("Electronic")
                .album("Dance Hits")
                .lrclibId("lrc-2")
                .status(StatusEnum.ACTIVE)
                .songMetadata(metadata)
                .createdAt(LocalDateTime.now())
                .build();

        SongDto dto = SongDto.fromEntity(song);

        assertThat(dto).isNotNull();
        assertThat(dto.id()).isEqualTo("song-2");
        assertThat(dto.totalStreams()).isEqualTo(7420L);
    }

    @Test
    @DisplayName("fromEntity maps stored audio features (V15) onto the DTO")
    void shouldMapAudioFeaturesFromEntity() {
        Song song = Song.builder().id("song-a").title("T").artistName("A").status(StatusEnum.ACTIVE)
                .tempo(124.5).energy(0.81).valence(0.42).danceability(0.67).build();

        SongDto dto = SongDto.fromEntity(song);

        assertThat(dto.tempo()).isEqualTo(124.5);
        assertThat(dto.energy()).isEqualTo(0.81);
        assertThat(dto.valence()).isEqualTo(0.42);
        assertThat(dto.danceability()).isEqualTo(0.67);
        assertThat(dto.hasAudioFeatures()).isTrue();
    }

    @Test
    @DisplayName("fromEntity leaves audio features null for songs not yet analysed")
    void shouldLeaveAudioFeaturesNullWhenEntityHasNone() {
        SongDto dto = SongDto.fromEntity(Song.builder().id("song-b").build());
        assertThat(dto.tempo()).isNull();
        assertThat(dto.energy()).isNull();
        assertThat(dto.valence()).isNull();
        assertThat(dto.danceability()).isNull();
        assertThat(dto.acousticness()).isNull();
        assertThat(dto.instrumentalness()).isNull();
        assertThat(dto.liveness()).isNull();
        assertThat(dto.speechiness()).isNull();
        assertThat(dto.loudness()).isNull();
        assertThat(dto.key()).isNull();
        assertThat(dto.mode()).isNull();
        assertThat(dto.hasAudioFeatures()).isFalse();
    }

    @Test
    @DisplayName("fromEntity and withAudioFeatures(AudioProfile) map all 7 extended V31 audio features")
    void shouldMapAll11AudioFeaturesFromEntityAndProfile() {
        Song song = Song.builder().id("song-c").title("T").artistName("A").status(StatusEnum.ACTIVE)
                .tempo(120.0).energy(0.7).valence(0.5).danceability(0.6)
                .acousticness(0.3).instrumentalness(0.02).liveness(0.15)
                .speechiness(0.04).loudness(-6.8).key(5).mode(0).build();

        SongDto dto = SongDto.fromEntity(song);
        assertThat(dto.acousticness()).isEqualTo(0.3);
        assertThat(dto.instrumentalness()).isEqualTo(0.02);
        assertThat(dto.liveness()).isEqualTo(0.15);
        assertThat(dto.speechiness()).isEqualTo(0.04);
        assertThat(dto.loudness()).isEqualTo(-6.8);
        assertThat(dto.key()).isEqualTo(5);
        assertThat(dto.mode()).isEqualTo(0);

        me.one_org.melody.Recommendation.AudioProfile updated = new me.one_org.melody.Recommendation.AudioProfile(
                100.0, 0.4, 0.3, 0.5, 0.85, 0.1, 0.08, 0.03, -11.0, 2, 1);
        SongDto copied = dto.withAudioFeatures(updated);
        assertThat(copied.tempo()).isEqualTo(100.0);
        assertThat(copied.acousticness()).isEqualTo(0.85);
        assertThat(copied.loudness()).isEqualTo(-11.0);
        assertThat(copied.key()).isEqualTo(2);
        assertThat(copied.mode()).isEqualTo(1);
    }
}
