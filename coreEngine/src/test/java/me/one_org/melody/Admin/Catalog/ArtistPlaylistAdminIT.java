package me.one_org.melody.Admin.Catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Admin.Common.AdminApiException;
import me.one_org.melody.Admin.Common.Counters;
import me.one_org.melody.Admin.Common.EngineSync;
import me.one_org.melody.Admin.Common.ImageKit;
import me.one_org.melody.Admin.Common.Pipeline;

/** Asli Postgres: artists (followers / songs ginti, sort, cover swap, soft delete) aur playlists (streams, songs jodna). */
@Testcontainers(disabledWithoutDocker = true)
class ArtistPlaylistAdminIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static JdbcClient client;

    final List<String> events = new ArrayList<>();
    EngineSync engines;
    ImageKit imageKit;
    ArtistAdminService artists;
    PlaylistAdminService playlists;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds).locations("filesystem:../migration/src/main/resources/db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        client = JdbcClient.create(ds);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void seed() {
        for (String t : List.of("playlist_songs", "playlists", "song_metadata", "songs", "artist_metadata", "artists", "delete_jobs")) {
            jdbc.update("DELETE FROM " + t);
        }
        jdbc.update("""
                INSERT INTO artists (id, name, cover_image_key, status, created_at)
                VALUES ('a1','Arijit Singh','c1','ACTIVE', now() - interval '2 day'),
                       ('a2','Badshah','c2','ACTIVE', now() - interval '1 day')
                """);
        jdbc.update("INSERT INTO artist_metadata (artist_id, artist_name, followers_count) VALUES ('a1','Arijit Singh',50),('a2','Badshah',5)");
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id, created_at)
                VALUES ('s1','One','Arijit Singh',1,'k','i','hi','0','ACTIVE','j1', now() - interval '1 day'),
                       ('s2','Two','Arijit Singh, Badshah',1,'k','i','hi','0','ACTIVE','j2', now())
                """);
        jdbc.update("INSERT INTO song_metadata (id, song_id, total_streams) VALUES ('m1','s1',100),('m2','s2',20)");
        events.clear();
        Counters counters = new Counters(new PaginationMetaDataService(client));
        Pipeline pipeline = new Pipeline((name, data, id) -> events.add(name), client);
        engines = mock(EngineSync.class);
        imageKit = mock(ImageKit.class);
        artists = new ArtistAdminService(client, counters, engines, imageKit, pipeline);
        playlists = new PlaylistAdminService(client, counters, engines, imageKit, pipeline);
    }

    @Test
    @SuppressWarnings("unchecked")
    void artistsListCreateUpdateDelete() {
        Map<String, Object> page = artists.list(0, 20, null, null, "followers");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) page.get("content");
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("a1", "a2");
        assertThat(rows.get(0)).containsEntry("followersCount", 50).containsEntry("songCount", 2);
        assertThat(rows.get(1)).containsEntry("songCount", 1);

        assertThatThrownBy(() -> artists.create(Map.of("name", " "))).isInstanceOf(AdminApiException.class);
        Map<String, Object> made = artists.create(Map.of("name", " New One ", "dob", "1990-05-01"));
        assertThat(made).containsEntry("name", "New One").containsEntry("dob", "1990-05-01T00:00");
        verify(engines).artist((String) made.get("id"));

        Map<String, Object> updated = artists.update("a1", Map.of("name", "Arijit", "coverImageKey", "c-new"));
        assertThat(updated).containsEntry("name", "Arijit").doesNotContainKey("about").containsEntry("coverImageKey", "c-new");
        verify(imageKit).delete("c1");

        Map<String, Object> songs = artists.songs("a2", 0, 20, null);
        assertThat((List<?>) songs.get("content")).hasSize(1);

        artists.delete("a2");
        assertThat(jdbc.queryForObject("SELECT status FROM artists WHERE id = 'a2'", String.class)).isEqualTo("DELETED");
        assertThat(events).containsExactly("audio/delete.algolia");
    }

    @Test
    void onlyOneArtistIsFeaturedOnHome() {
        assertThat(artists.get("a1")).containsEntry("featured", false);
        assertThat(artists.update("a1", Map.of("featured", true))).containsEntry("featured", true);

        // Naya chuno to purana hat jaata hai
        assertThat(artists.update("a2", Map.of("featured", "true"))).containsEntry("featured", true);
        assertThat(artists.get("a1")).containsEntry("featured", false);

        artists.update("a2", Map.of("featured", false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM artists WHERE featured_at IS NOT NULL", Long.class)).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void playlistsSongsAndStreams() {
        Map<String, Object> p = playlists.create(Map.of("name", "Chill"));
        String id = (String) p.get("id");
        assertThat(p).containsEntry("totalSongs", 0).containsEntry("coverImageKey", "");

        playlists.addSong(id, Map.of("songId", "s1"));
        playlists.addSong(id, Map.of("songId", "s1"));    // dobara = kuch nahi
        Map<String, Object> after = playlists.addSong(id, Map.of("songId", "s2"));
        assertThat(after).containsEntry("totalSongs", 2);
        assertThatThrownBy(() -> playlists.addSong(id, Map.of())).isInstanceOf(AdminApiException.class);

        Map<String, Object> list = playlists.list(0, 20, "chi", null);
        assertThat(((List<Map<String, Object>>) list.get("content")).get(0)).containsEntry("streams", 120L);
        assertThat((List<?>) playlists.songs(id, 0, 20, null, null).get("content")).hasSize(2);

        assertThat(playlists.removeSong(id, "s1")).containsEntry("totalSongs", 1);
        assertThat(playlists.update(id, Map.of("videoKey", "v1"))).containsEntry("videoKey", "v1");
        assertThat(playlists.update(id, Map.of("videoKey", "null"))).containsEntry("videoKey", null);
        verify(imageKit).delete("v1");

        playlists.delete(id);
        assertThat(jdbc.queryForObject("SELECT status FROM playlists WHERE id = ?", String.class, id)).isEqualTo("DELETED");
    }
}
