package me.one_org.melody.Services.Api;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import me.one_org.melody.Dto.Controllers.Api.ArtistDto;
import me.one_org.melody.Dto.Controllers.Api.PlaylistDto;
import me.one_org.melody.Entity.Playlist;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Exceptions.ResourceNotFoundException;
import me.one_org.melody.Repository.PlaylistsRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit test: PlaylistApiService ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class PlaylistApiServiceTest {

    @Mock
    private PlaylistsRepository playlistsRepository;

    @Mock
    private PaginationMetaDataService paginationMetaDataService;

    @Mock
    private ArtistApiService artistApiService;

    @Mock
    private UserGenrePreferenceService userGenrePreferenceService;

    @InjectMocks
    private PlaylistApiService playlistApiService;

    @Test
    @DisplayName("getPlaylistsPaginated should return empty list on out-of-bounds or invalid params")
    void getPlaylistsPaginatedOutOfBounds() {
        assertThat(playlistApiService.getPlaylistsPaginated(-1, 10)).isEmpty();
        assertThat(playlistApiService.getPlaylistsPaginated(0, 0)).isEmpty();

        when(paginationMetaDataService.getMetaData("PlaylistsEntity")).thenReturn(null);
        when(playlistsRepository.findAllPaginated(0, 10)).thenReturn(java.util.List.of());
        assertThat(playlistApiService.getPlaylistsPaginated(0, 10)).isEmpty();
    }

    @Test
    @DisplayName("getPlaylistById should return playlist or throw ResourceNotFoundException")
    void getPlaylistById() {
        Playlist playlist = Playlist.builder().id("pl-1").name("Today's Hits").build();
        when(playlistsRepository.findById("pl-1")).thenReturn(Optional.of(playlist));
        when(playlistsRepository.findById("pl-none")).thenReturn(Optional.empty());

        assertThat(playlistApiService.getPlaylistById("pl-1").name()).isEqualTo("Today's Hits");
        assertThatThrownBy(() -> playlistApiService.getPlaylistById("pl-none"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Playlist not found with id: pl-none");
    }

    @Test
    @DisplayName("getHomePlaylistsForUser ranks history/favs, then followed artists, then genres, then fills active")
    void getHomePlaylistsForUserPersonalizedOrder() {
        Playlist pHistory = Playlist.builder().id("p-hist").name("Late Night").status(StatusEnum.ACTIVE).totalSongs(20).build();
        Playlist pArtist = Playlist.builder().id("p-art").name("Arijit Singh Essentials").status(StatusEnum.ACTIVE).totalSongs(25).build();
        Playlist pGenre = Playlist.builder().id("p-gen").name("Desi Hip-Hop").status(StatusEnum.ACTIVE).totalSongs(22).build();
        Playlist pOther = Playlist.builder().id("p-oth").name("Morning Coffee").status(StatusEnum.ACTIVE).totalSongs(20).build();
        Playlist pEmpty = Playlist.builder().id("p-empty").name("Empty").status(StatusEnum.ACTIVE).totalSongs(0).build();
        Playlist pInactive = Playlist.builder().id("p-off").name("Hidden").status(StatusEnum.DELETED).totalSongs(10).build();

        when(playlistsRepository.findAllPaginated(0, 50))
                .thenReturn(List.of(pOther, pEmpty, pInactive, pGenre, pArtist, pHistory));
        when(playlistsRepository.findPersonalizedPlaylistIds(eq("u-1"), any()))
                .thenReturn(List.of("p-hist"));
        when(artistApiService.getFollowedArtists("u-1"))
                .thenReturn(List.of(new ArtistDto("a-1", "Arijit Singh", null, null, StatusEnum.ACTIVE, 100L, null)));
        when(userGenrePreferenceService.getPreferences("u-1"))
                .thenReturn(List.of("Hip-Hop"));

        List<PlaylistDto> result = playlistApiService.getHomePlaylistsForUser("u-1", 4);

        assertThat(result).extracting(PlaylistDto::id)
                .containsExactly("p-hist", "p-art", "p-gen", "p-oth");
    }

    @Test
    @DisplayName("getHomePlaylistsForUser returns active non-empty playlists for anonymous user")
    void getHomePlaylistsForUserAnonymous() {
        Playlist p1 = Playlist.builder().id("p-1").name("Party").status(StatusEnum.ACTIVE).totalSongs(15).build();
        Playlist p2 = Playlist.builder().id("p-2").name("Empty").status(StatusEnum.ACTIVE).totalSongs(0).build();
        Playlist p3 = Playlist.builder().id("p-3").name("90s Hits").status(StatusEnum.ACTIVE).totalSongs(20).build();

        when(playlistsRepository.findAllPaginated(0, 50))
                .thenReturn(List.of(p1, p2, p3));

        List<PlaylistDto> result = playlistApiService.getHomePlaylistsForUser(null, 2);

        assertThat(result).extracting(PlaylistDto::id).containsExactlyInAnyOrder("p-1", "p-3");
    }

    @Test
    @DisplayName("getHomePlaylistsForUser returns varied selections across repeated requests while keeping tier priority")
    void getHomePlaylistsForUserVariesAcrossRequests() {
        List<Playlist> all = java.util.stream.IntStream.rangeClosed(1, 15)
                .mapToObj(i -> Playlist.builder()
                        .id("p-" + i)
                        .name("Playlist " + i)
                        .status(StatusEnum.ACTIVE)
                        .totalSongs(10 + i)
                        .build())
                .toList();

        when(playlistsRepository.findAllPaginated(0, 50)).thenReturn(all);
        when(playlistsRepository.findPersonalizedPlaylistIds(eq("u-1"), any()))
                .thenReturn(List.of("p-1", "p-2", "p-3"));

        java.util.Set<List<String>> seenOrders = new java.util.HashSet<>();
        for (int i = 0; i < 15; i++) {
            List<PlaylistDto> res = playlistApiService.getHomePlaylistsForUser("u-1", 5);
            assertThat(res).hasSize(5);
            // History/favourites tier (p-1, p-2, p-3) always occupies the first 3 slots
            assertThat(res.subList(0, 3))
                    .extracting(PlaylistDto::id)
                    .containsExactlyInAnyOrder("p-1", "p-2", "p-3");
            seenOrders.add(res.stream().map(PlaylistDto::id).toList());
        }

        assertThat(seenOrders.size()).isGreaterThan(1);
    }
}
