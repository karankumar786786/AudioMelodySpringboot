package me.one_org.melody.Services.Api;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import me.one_org.melody.Dto.Controllers.Api.ArtistDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Dto.Controllers.PaginatedResponseDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Recommendation.RecommendationRankingEngine;
import me.one_org.melody.Repository.SongsRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * Unit test: VideosApiService ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class VideosApiServiceTest {

    @Mock
    private SongsRepository songsRepository;

    @Mock
    private ArtistApiService artistApiService;

    @Mock
    private UserGenrePreferenceService userGenrePreferenceService;

    @Mock
    private RecommendationRankingEngine rankingEngine;

    @InjectMocks
    private VideosApiService videosApiService;

    @Test
    @DisplayName("getVideos should return paginated videos with latest sort")
    void getVideosLatest() {
        Song videoSong = Song.builder()
                .id("v-1")
                .title("Video 1")
                .artistName("Artist A")
                .fullVideoKey("videos/v1.m3u8")
                .genre("Pop")
                .build();

        when(songsRepository.findVideosLatest(eq("Pop"), eq("Hindi"), any(PageRequest.class)))
                .thenReturn(List.of(videoSong));
        when(songsRepository.countVideos(eq("Pop"), eq("Hindi"))).thenReturn(1L);

        PaginatedResponseDto<SongDto> result = videosApiService.getVideos(0, 10, "Pop", "Hindi", "latest");

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).title()).isEqualTo("Video 1");
        assertThat(result.page()).isEqualTo(0);
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.paginationMetaData().totalCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getVideos should return popular videos when sort is popular")
    void getVideosPopular() {
        Song videoSong = Song.builder()
                .id("v-2")
                .title("Popular Video")
                .artistName("Artist B")
                .fullVideoKey("videos/v2.m3u8")
                .build();

        when(songsRepository.findVideosPopular(isNull(), isNull(), any(PageRequest.class)))
                .thenReturn(List.of(videoSong));
        when(songsRepository.countVideos(isNull(), isNull())).thenReturn(1L);

        PaginatedResponseDto<SongDto> result = videosApiService.getVideos(0, 15, null, null, "popular");

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).title()).isEqualTo("Popular Video");
    }

    @Test
    @DisplayName("getTrendingVideos should return trending list")
    void getTrendingVideos() {
        Song song = Song.builder()
                .id("v-trending")
                .title("Trending Video")
                .fullVideoKey("videos/trending.m3u8")
                .build();

        when(songsRepository.findTrendingVideos(eq(15), eq("7d"), isNull(), isNull()))
                .thenReturn(List.of(song));

        List<SongDto> result = videosApiService.getTrendingVideos(15, "7d", null, null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("v-trending");
    }

    @Test
    @DisplayName("getRelatedVideos should query related by artist and genre")
    void getRelatedVideos() {
        Song current = Song.builder()
                .id("current-v")
                .title("Current Video")
                .artistName("Arijit Singh")
                .genre("Romantic")
                .fullVideoKey("videos/current.m3u8")
                .build();

        Song related = Song.builder()
                .id("related-v")
                .title("Related Video")
                .artistName("Arijit Singh")
                .genre("Romantic")
                .fullVideoKey("videos/related.m3u8")
                .build();

        when(songsRepository.findById("current-v")).thenReturn(Optional.of(current));
        when(songsRepository.findRelatedVideos(eq("current-v"), eq("Arijit Singh"), eq("Romantic"), eq(10)))
                .thenReturn(List.of(related));

        List<SongDto> result = videosApiService.getRelatedVideos("current-v", 10);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("related-v");
        assertThat(result.get(0).title()).isEqualTo("Related Video");
    }

    @Test
    @DisplayName("getVideosByArtist should return artist videos")
    void getVideosByArtist() {
        Song song = Song.builder()
                .id("v-artist")
                .title("Artist Track")
                .artistName("Taylor Swift")
                .fullVideoKey("videos/taylor.m3u8")
                .build();

        when(songsRepository.findVideosByArtist(eq("Taylor Swift"), any(PageRequest.class)))
                .thenReturn(List.of(song));
        when(songsRepository.countVideosByArtist(eq("Taylor Swift"))).thenReturn(1L);

        PaginatedResponseDto<SongDto> result = videosApiService.getVideosByArtist("Taylor Swift", 0, 10);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).title()).isEqualTo("Artist Track");
        assertThat(result.paginationMetaData().totalCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getVideosForYou prioritizes followed artists then preferred genres and caps per artist")
    void getVideosForYouPersonalizedAndDiverse() {
        Song vFollowed1 = Song.builder().id("v1").title("F1").artistName("Arijit Singh").genre("Bollywood").fullVideoKey("v/1").build();
        Song vFollowed2 = Song.builder().id("v2").title("F2").artistName("Arijit Singh").genre("Bollywood").fullVideoKey("v/2").build();
        Song vFollowed3 = Song.builder().id("v3").title("F3").artistName("Arijit Singh").genre("Bollywood").fullVideoKey("v/3").build();
        Song vGenre = Song.builder().id("v4").title("G1").artistName("Honey Singh").genre("Pop, Hip-Hop").fullVideoKey("v/4").build();
        Song vOther = Song.builder().id("v5").title("O1").artistName("Kumar Sanu").genre("Romantic").fullVideoKey("v/5").build();

        when(songsRepository.findVideosPopular(isNull(), isNull(), any(PageRequest.class)))
                .thenReturn(List.of(vOther, vGenre, vFollowed1, vFollowed2, vFollowed3));
        when(artistApiService.getFollowedArtists("u-1"))
                .thenReturn(List.of(new ArtistDto("a1", "Arijit Singh", null, null, me.one_org.melody.Enums.StatusEnum.ACTIVE, 100L, null)));
        when(userGenrePreferenceService.getPreferences("u-1"))
                .thenReturn(List.of("Hip-Hop"));

        List<SongDto> result = videosApiService.getVideosForYou("u-1", 4);

        // Max 2 Arijit videos first (shuffled within tier), then preferred genre (Honey Singh), then other popular (Kumar Sanu)
        assertThat(result).hasSize(4);
        assertThat(result.subList(0, 2)).extracting(SongDto::id).allMatch(id -> java.util.Set.of("v1", "v2", "v3").contains(id));
        assertThat(result.get(2).id()).isEqualTo("v4");
        assertThat(result.get(3).id()).isEqualTo("v5");
    }

    @Test
    @DisplayName("getSimilarVideos delegates to rankingEngine.rankSimilarSongs excluding seed and excludeIds")
    void getSimilarVideosUsesSoundFirstRanking() {
        Song seed = Song.builder().id("seed").title("Seed").artistName("Arijit Singh").genre("Bollywood").fullVideoKey("v/s").build();
        Song v1 = Song.builder().id("v1").title("V1").artistName("Arijit Singh").genre("Bollywood").fullVideoKey("v/1").build();
        SongDto dto1 = SongDto.fromEntity(v1);

        when(songsRepository.findById("seed")).thenReturn(Optional.of(seed));
        when(songsRepository.findRelatedVideos(eq("seed"), eq("Arijit Singh"), eq("Bollywood"), eq(30)))
                .thenReturn(List.of(v1));
        when(songsRepository.findVideosPopular(isNull(), isNull(), any(PageRequest.class)))
                .thenReturn(List.of());
        when(rankingEngine.rankSimilarSongs(eq(seed), any(), anyList(), eq(java.util.Set.of("seed", "ex-1")), eq(5)))
                .thenReturn(List.of(dto1));

        List<SongDto> result = videosApiService.getSimilarVideos("seed", List.of("ex-1"), 5);

        assertThat(result).extracting(SongDto::id).containsExactly("v1");
    }

    @Test
    @DisplayName("getVideosForYou returns varied selections across repeated requests while capping 2 per primary artist")
    void getVideosForYouVariesAcrossRequests() {
        List<Song> pool = java.util.stream.IntStream.rangeClosed(1, 16)
                .mapToObj(i -> Song.builder()
                        .id("v-" + i)
                        .title("Video " + i)
                        .artistName("Artist " + ((i - 1) / 2))
                        .genre("Bollywood")
                        .fullVideoKey("v/" + i)
                        .build())
                .toList();

        when(songsRepository.findVideosPopular(isNull(), isNull(), any(PageRequest.class))).thenReturn(pool);

        java.util.Set<List<String>> seenOrders = new java.util.HashSet<>();
        for (int i = 0; i < 15; i++) {
            List<SongDto> res = videosApiService.getVideosForYou(null, 6);
            assertThat(res).hasSize(6);
            java.util.Map<String, Long> artistCounts = res.stream()
                    .collect(java.util.stream.Collectors.groupingBy(
                            SongDto::artistName, java.util.stream.Collectors.counting()));
            assertThat(artistCounts.values()).allMatch(c -> c <= 2);
            seenOrders.add(res.stream().map(SongDto::id).toList());
        }

        assertThat(seenOrders.size()).isGreaterThan(1);
    }
}

