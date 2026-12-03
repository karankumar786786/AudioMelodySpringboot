package me.one_org.melody.Services.Api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Repository.UsersRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit test: InteractionApiService ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class InteractionApiServiceTest {

    @Mock
    private UsersRepository usersRepository;

    @Mock
    private SongsRepository songsRepository;

    @Mock
    private PaginationMetaDataService paginationMetaDataService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private InteractionApiService interactionApiService;

    @Test
    @DisplayName("Should return paginated favourites and count metadata")
    void shouldReturnPaginatedFavourites() {
        when(usersRepository.findFavouriteSongsPaginated("user-1", 0, 20)).thenReturn(java.util.List.of());
        var list = interactionApiService.getFavouritesPaginated("user-1", 0, 20);
        assertThat(list).isEmpty();

        when(usersRepository.countFavouriteSongs("user-1")).thenReturn(5L);
        var meta = interactionApiService.getFavouritesPaginationMetaData("user-1");
        assertThat(meta.totalCount()).isEqualTo(5L);
    }
}
