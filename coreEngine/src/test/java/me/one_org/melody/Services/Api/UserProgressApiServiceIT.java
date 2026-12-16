package me.one_org.melody.Services.Api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Dto.Controllers.Api.UpdateProgressRequestDto;
import me.one_org.melody.Dto.Controllers.Api.UserProgressDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Repository.SongsRepository;

/** Asli Postgres: playback progress save (upsert), padhna (song ke saath), 30 din purana = nahi, aur hatana. */
@Testcontainers(disabledWithoutDocker = true)
class UserProgressApiServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static UserProgressApiService service;

    @BeforeAll
    static void setUp() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        jdbc.update("INSERT INTO users (id, user_name, email) VALUES ('u1','a','a@x.com'),('u2','b','b@x.com')");
        SongsRepository songs = mock(SongsRepository.class);
        when(songs.findById("song-100")).thenReturn(Optional.of(Song.builder().id("song-100").title("Starboy").build()));
        service = new UserProgressApiService(JdbcClient.create(ds), songs);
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
        assertThat(read.song().title()).isEqualTo("Starboy");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_progress", Long.class)).isEqualTo(1L);

        service.clearProgress("u1");
        assertThat(service.getProgress("u1")).isNull();
    }

    @Test
    void oldProgressCountsAsNone() {
        service.saveProgress("u2", new UpdateProgressRequestDto("song-100", 10.0, 100.0, null, null));
        jdbc.update("UPDATE user_progress SET updated_at = now() - interval '31 day' WHERE user_id = 'u2'");
        assertThat(service.getProgress("u2")).isNull();
        assertThat(service.getProgress(" ")).isNull();
    }
}
