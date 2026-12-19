package me.one_org.melody.Services.Api;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import me.one_org.melody.AlgoliaSearch.AlgoliaSearch;
import me.one_org.melody.Dto.Controllers.Api.ArtistFollowStatusDto;
import me.one_org.melody.Entity.Artist;
import me.one_org.melody.Entity.PaginationMetaData;
import me.one_org.melody.Entity.User;
import me.one_org.melody.Exceptions.ResourceNotFoundException;
import me.one_org.melody.Repository.ArtistFollowEventRepository;
import me.one_org.melody.Repository.ArtistMetadataRepository;
import me.one_org.melody.Repository.ArtistsRepository;
import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Repository.UsersRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * Unit test: ArtistApiService ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class ArtistApiServiceTest {

    @Mock
    private ArtistsRepository artistsRepository;
    @Mock
    private SongsRepository songsRepository;
    @Mock
    private UsersRepository usersRepository;
    @Mock
    private AlgoliaSearch algoliaSearch;
    @Mock
    private PaginationMetaDataService paginationMetaDataService;
    @Mock
    private ArtistMetadataRepository artistMetadataRepository;
    @Mock
    private ArtistFollowEventRepository artistFollowEventRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private ArtistApiService artistApiService;

    @Test
    @DisplayName("getArtistsPaginated should return empty list on out-of-bounds or zero count")
    void getArtistsPaginatedOutOfBounds() {
        when(paginationMetaDataService.getMetaData("ArtistsEntity")).thenReturn(null);
        when(artistsRepository.findAllPaginated(0, 10)).thenReturn(java.util.List.of());
        assertThat(artistApiService.getArtistsPaginated(0, 10)).isEmpty();

        PaginationMetaData meta = PaginationMetaData.builder().totalCount(5L).build();
        when(paginationMetaDataService.getMetaData("ArtistsEntity")).thenReturn(meta);
        assertThat(artistApiService.getArtistsPaginated(1, 10)).isEmpty();
    }

    @Test
    @DisplayName("getFeaturedArtist: admin ka chuna hua pehle, warna top followed, koi na ho to null")
    void getFeaturedArtist() {
        Artist picked = Artist.builder().id("art-2").name("Badshah").build();
        Artist top = Artist.builder().id("art-1").name("Arijit").build();
        when(artistsRepository.findFeaturedQuery(any())).thenReturn(java.util.List.of(picked));
        assertThat(artistApiService.getFeaturedArtist().id()).isEqualTo("art-2");
        verify(artistsRepository, never()).findAllPaginated(anyInt(), anyInt());

        when(artistsRepository.findFeaturedQuery(any())).thenReturn(java.util.List.of());
        when(artistsRepository.findAllPaginated(0, 1)).thenReturn(java.util.List.of(top));
        assertThat(artistApiService.getFeaturedArtist().id()).isEqualTo("art-1");

        when(artistsRepository.findAllPaginated(0, 1)).thenReturn(java.util.List.of());
        assertThat(artistApiService.getFeaturedArtist()).isNull();
    }

    @Test
    @DisplayName("getArtistById should return artist or throw ResourceNotFoundException")
    void getArtistById() {
        Artist artist = Artist.builder().id("art-1").name("Queen").build();
        when(artistsRepository.findById("art-1")).thenReturn(Optional.of(artist));
        when(artistsRepository.findById("art-none")).thenReturn(Optional.empty());

        assertThat(artistApiService.getArtistById("art-1").name()).isEqualTo("Queen");
        assertThatThrownBy(() -> artistApiService.getArtistById("art-none"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Artist not found with id: art-none");
    }

    @Test
    @DisplayName("followArtist should increment followers, persist event, and publish telemetry")
    void followArtist() {
        Artist artist = Artist.builder().id("art-2").name("Beatles").build();
        User user = User.builder().id("u-1").build();

        when(artistsRepository.findById("art-2")).thenReturn(Optional.of(artist));
        when(artistFollowEventRepository.isUserFollowingArtist("u-1", "art-2")).thenReturn(false);
        when(usersRepository.getReferenceById("u-1")).thenReturn(user);
        when(artistMetadataRepository.findFollowersCountById("art-2")).thenReturn(Optional.of(100L));

        ArtistFollowStatusDto status = artistApiService.followArtist("u-1", "art-2");

        assertThat(status.isFollowing()).isTrue();
        assertThat(status.followersCount()).isEqualTo(100L);
        verify(artistFollowEventRepository).save(any());
        verify(artistMetadataRepository).incrementFollowers("art-2", "Beatles");
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("unfollowArtist should decrement followers, persist event, and publish telemetry")
    void unfollowArtist() {
        Artist artist = Artist.builder().id("art-3").name("Pink Floyd").build();
        User user = User.builder().id("u-1").build();

        when(artistsRepository.findById("art-3")).thenReturn(Optional.of(artist));
        when(artistFollowEventRepository.isUserFollowingArtist("u-1", "art-3")).thenReturn(true);
        when(usersRepository.getReferenceById("u-1")).thenReturn(user);
        when(artistMetadataRepository.findFollowersCountById("art-3")).thenReturn(Optional.of(99L));

        ArtistFollowStatusDto status = artistApiService.unfollowArtist("u-1", "art-3");

        assertThat(status.isFollowing()).isFalse();
        assertThat(status.followersCount()).isEqualTo(99L);
        verify(artistFollowEventRepository).save(any());
        verify(artistMetadataRepository).decrementFollowers("art-3");
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("getFollowedArtists keeps follow order, skips missing artists and is empty without a user")
    void getFollowedArtistsKeepsOrder() {
        Artist a1 = Artist.builder().id("art-1").name("Alka Yagnik").build();
        Artist a2 = Artist.builder().id("art-2").name("Kumar Sanu").build();
        when(artistFollowEventRepository.findFollowedArtistIds("u-1"))
                .thenReturn(java.util.List.of("art-2", "art-gone", "art-1"));
        when(artistsRepository.findAllByIds(java.util.List.of("art-2", "art-gone", "art-1")))
                .thenReturn(java.util.List.of(a1, a2));

        assertThat(artistApiService.getFollowedArtists("u-1"))
                .extracting(me.one_org.melody.Dto.Controllers.Api.ArtistDto::id)
                .containsExactly("art-2", "art-1");
        assertThat(artistApiService.getFollowedArtists(null)).isEmpty();

        when(artistFollowEventRepository.findFollowedArtistIds("u-2")).thenReturn(java.util.List.of());
        assertThat(artistApiService.getFollowedArtists("u-2")).isEmpty();
        verify(artistsRepository, never()).findAllByIds(java.util.List.of());
    }

    @Test
    @DisplayName("getHomeArtistsForUser puts followed artists first, fills with popular, deduplicates and caps at limit")
    void getHomeArtistsForUserPrioritizesFollowedAndCaps() {
        Artist followed1 = Artist.builder().id("a-2").name("Arijit Singh").build();
        Artist followed2 = Artist.builder().id("a-3").name("Shreya Ghoshal").build();
        Artist pop1 = Artist.builder().id("a-1").name("Udit Narayan").build();
        Artist pop2 = Artist.builder().id("a-2").name("Arijit Singh").build(); // duplicate of followed1
        Artist pop3 = Artist.builder().id("a-4").name("Kumar Sanu").build();

        when(artistFollowEventRepository.findFollowedArtistIds("u-1"))
                .thenReturn(java.util.List.of("a-2", "a-3"));
        when(artistsRepository.findAllByIds(java.util.List.of("a-2", "a-3")))
                .thenReturn(java.util.List.of(followed1, followed2));
        when(artistsRepository.findAllPaginated(0, 6))
                .thenReturn(java.util.List.of(pop1, pop2, pop3));

        java.util.List<me.one_org.melody.Dto.Controllers.Api.ArtistDto> result =
                artistApiService.getHomeArtistsForUser("u-1", 3);

        assertThat(result)
                .extracting(me.one_org.melody.Dto.Controllers.Api.ArtistDto::id)
                .containsExactly("a-2", "a-3", "a-1");
    }

    @Test
    @DisplayName("getHomeArtistsForUser returns popular artists when user is anonymous")
    void getHomeArtistsForUserAnonymous() {
        Artist pop1 = Artist.builder().id("a-1").name("Udit Narayan").build();
        Artist pop2 = Artist.builder().id("a-2").name("Alka Yagnik").build();
        when(artistsRepository.findAllPaginated(0, 4))
                .thenReturn(java.util.List.of(pop1, pop2));

        assertThat(artistApiService.getHomeArtistsForUser(null, 2))
                .extracting(me.one_org.melody.Dto.Controllers.Api.ArtistDto::id)
                .containsExactly("a-1", "a-2");
    }
}
