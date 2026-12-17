package me.one_org.melody.Services.Api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import me.one_org.melody.Dto.Controllers.Api.UpdateProgressRequestDto;
import me.one_org.melody.Dto.Controllers.Api.UserProgressDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Support.TestValkey;

/** Asli Valkey: playback progress save (overwrite), padhna (song ke saath), 30 din ka TTL, aur hatana. */
@Testcontainers(disabledWithoutDocker = true)
class UserProgressApiServiceIT {

    StringRedisTemplate redis;
    UserProgressApiService service;

    @BeforeEach
    void setUp() {
        redis = TestValkey.template();
        TestValkey.flush();
        SongsRepository songs = mock(SongsRepository.class);
        when(songs.findById("song-100")).thenReturn(Optional.of(Song.builder().id("song-100").title("Starboy").build()));
        service = new UserProgressApiService(TestValkey.kv(), songs);
    }

    @Test
    void saveReadOverwriteAndClear() {
        UserProgressDto saved = service.saveProgress("u1", new UpdateProgressRequestDto("song-100", 60.0, 240.0, "playlist", "pl-1"));
        assertThat(saved.progressPercent()).isEqualTo(25.0);
        service.saveProgress("u1", new UpdateProgressRequestDto("song-100", 120.0, 240.0, "playlist", "pl-1"));

        UserProgressDto read = service.getProgress("u1");
        assertThat(read.currentTime()).isEqualTo(120.0);
        assertThat(read.progressPercent()).isEqualTo(50.0);
        assertThat(read.contextId()).isEqualTo("pl-1");
        assertThat(read.updatedAt()).isNotNull();
        assertThat(read.song().title()).isEqualTo("Starboy");
        assertThat(redis.keys("state:progress:*")).containsExactly("state:progress:u1");
        assertThat(redis.getExpire("state:progress:u1")).isGreaterThan(UserProgressApiService.PROGRESS_TTL.toSeconds() - 60);

        service.clearProgress("u1");
        assertThat(service.getProgress("u1")).isNull();
    }

    @Test
    void missingProgressAndBlankUser() {
        service.saveProgress("u2", new UpdateProgressRequestDto("song-gone", 10.0, 100.0, null, null));
        UserProgressDto read = service.getProgress("u2");
        assertThat(read.contextType()).isEqualTo("default");
        assertThat(read.song()).isNull();
        assertThat(service.getProgress("u3")).isNull();
        assertThat(service.getProgress(" ")).isNull();
    }
}
