package me.one_org.melody.Services.General;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Entity.PaginationMetaData;

/** Asli Postgres: list counts ab source tables pe COUNT se aate hain (koi counter table nahi). */
@Testcontainers(disabledWithoutDocker = true)
class PaginationMetaDataServiceIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static PaginationMetaDataService service;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        service = new PaginationMetaDataService(JdbcClient.create(ds));
    }

    @BeforeEach
    void seed() {
        for (String t : new String[] {"playlist_songs", "song_metadata", "songs", "playlists", "artists"}) {
            jdbc.update("DELETE FROM " + t);
        }
        jdbc.update("""
                INSERT INTO artists (id, name, cover_image_key, status) VALUES
                  ('a1','Arijit','c','ACTIVE'), ('a2','50% Off','c','ACTIVE'), ('a3','Gone','c','DELETED')""");
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id) VALUES
                  ('s1','One','Arijit',1,'k','i','hi','0','ACTIVE','j1'),
                  ('s2','Two','Shreya, Arijit',1,'k','i','hi','0','ACTIVE','j2'),
                  ('s3','Three','Arijit',1,'k','i','hi','0','BLOCKED','j3'),
                  ('s4','Four','Someone',1,'k','i','hi','0','DELETED','j4'),
                  ('s5','Five','5000 Offers',1,'k','i','hi','0','ACTIVE','j5')""");
        jdbc.update("INSERT INTO playlists (id, name, cover_image_key, status, total_songs) VALUES ('p1','Mix','c','ACTIVE',2)");
        jdbc.update("INSERT INTO playlist_songs (playlist_id, song_id) VALUES ('p1','s1'), ('p1','s2')");
    }

    @Test
    void statusCountsComeFromTheTable() {
        PaginationMetaData songs = service.getMetaData("SongsEntity");
        assertThat(songs.getEntityName()).isEqualTo("SongsEntity");
        assertThat(songs.getTotalCount()).isEqualTo(5);
        assertThat(songs.getActiveCount()).isEqualTo(3);
        assertThat(songs.getBlockedCount()).isEqualTo(1);
        assertThat(songs.getDeletedCount()).isEqualTo(1);

        PaginationMetaData artists = service.getMetaData("ArtistsEntity");
        assertThat(artists.getTotalCount()).isEqualTo(3);
        assertThat(artists.getActiveCount()).isEqualTo(2);
        assertThat(artists.getDeletedCount()).isEqualTo(1);
    }

    @Test
    void playlistSongsCountsRows() {
        assertThat(service.getMetaData("PlaylistSongs_p1").getTotalCount()).isEqualTo(2);
        assertThat(service.getMetaData("PlaylistSongs_nope").getTotalCount()).isZero();
    }

    @Test
    void artistSongsCountsActiveSongsByNameAndFeaturedName() {
        // s1 (same naam) + s2 (featured) gine jaate hain; s3 BLOCKED hai, isliye nahi
        assertThat(service.getMetaData("ArtistSongs_a1").getActiveCount()).isEqualTo(2);
        // "50% Off" me % wildcard nahi banna chahiye - "5000 Offers" match nahi hona chahiye
        assertThat(service.getMetaData("ArtistSongs_a2").getTotalCount()).isZero();
        assertThat(service.getMetaData("ArtistSongs_missing").getTotalCount()).isZero();
    }

    @Test
    void unknownEntityIsRejected() {
        assertThat(PaginationMetaDataService.knows("JobsEntity")).isFalse();
        assertThat(PaginationMetaDataService.knows("PlaylistSongs_x")).isTrue();
        assertThatThrownBy(() -> service.getMetaData("JobsEntity")).isInstanceOf(IllegalArgumentException.class);
    }
}
