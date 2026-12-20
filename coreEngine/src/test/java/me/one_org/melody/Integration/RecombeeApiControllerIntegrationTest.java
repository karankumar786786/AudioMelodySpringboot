package me.one_org.melody.Integration;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import me.one_org.melody.Controllers.Api.RecombeeApiController;
import me.one_org.melody.Dto.Controllers.Api.RadioResponseDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Recommendation.Mood;
import me.one_org.melody.Services.Api.MoodRadioService;
import me.one_org.melody.Services.Api.RecommendationApiService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration test: RecombeeApiController ko poore Spring setup ke saath check karta hai (HTTP request -> controller -> service ->
 * repository). Bahar ki services (Recombee, Algolia, Redis) zaroorat ho to nakli (mock) hain.
 */
@ExtendWith(MockitoExtension.class)
class RecombeeApiControllerIntegrationTest {

    private MockMvc mockMvc;

    @Mock
    private RecommendationApiService recommendationApiService;

    @Mock
    private MoodRadioService moodRadioService;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new RecombeeApiController(recommendationApiService, moodRadioService))
                .setCustomArgumentResolvers(new me.one_org.melody.Utils.CurrentUserTestArgumentResolver())
                .build();
    }



    @Test
    @DisplayName("GET /api/recommendations/similar/{songId} should return similar songs")
    void shouldRecommendSimilar() throws Exception {
        SongDto song = new SongDto("s-sim-2", "Similar Song", "Artist Y", 200, "key", "img", null, null, null, null, false, "English", "Rock", "Album", "India", "lrc", null, 2500L, null);
        when(recommendationApiService.recommendSimilar("s-seed", List.of(), 5)).thenReturn(List.of(song));

        mockMvc.perform(get("/api/recommendations/similar/s-seed")
                        .param("count", "5")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-sim-2"));
    }

    @Test
    @DisplayName("GET /api/recommendations/radio should parse seed and excludeIds")
    void shouldRecommendRadio() throws Exception {
        SongDto song = new SongDto("s-rad-3", "Radio Song", "Artist Z", 220, "key", "img", null, null, null, null, false, "English", "Indie", "Album", "India", "lrc", null, 5000L, null);
        when(recommendationApiService.recommendRadio("seed-1", List.of("ex-1", "ex-2"), 10)).thenReturn(List.of(song));

        mockMvc.perform(get("/api/recommendations/radio")
                        .param("seedSongId", "seed-1")
                        .param("excludeIds", "ex-1,ex-2")
                        .param("count", "10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-rad-3"));
    }

    @Test
    @DisplayName("GET /api/recommendations/radio/session should return songs and recommId")
    void shouldRecommendRadioSession() throws Exception {
        SongDto song = new SongDto("s-rad-3", "Radio Song", "Artist Z", 220, "key", "img", null, null, null, null, false, "English", "Indie", "Album", "India", "lrc", null, 5000L, null);
        RadioResponseDto responseDto = new RadioResponseDto(List.of(song), "rec-token-123");
        when(recommendationApiService.recommendRadioSession("seed-1", List.of("ex-1", "ex-2"), 10)).thenReturn(responseDto);

        mockMvc.perform(get("/api/recommendations/radio/session")
                        .param("seedSongId", "seed-1")
                        .param("excludeIds", "ex-1,ex-2")
                        .param("count", "10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recommId").value("rec-token-123"))
                .andExpect(jsonPath("$.songs[0].id").value("s-rad-3"));
    }

    @Test
    @DisplayName("GET /api/recommendations/user should return personalized recommendations")
    void shouldRecommendForUser() throws Exception {
        SongDto song = new SongDto("s-user-1", "User Recommended Song", "Artist U", 210, "key", "img", null, null, null, null, false, "English", "Pop", "Album", "India", "lrc", null, 1500L, null);
        when(recommendationApiService.recommendForUser(any(), eq(10))).thenReturn(List.of(song));

        mockMvc.perform(get("/api/recommendations/user")
                        .param("count", "10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-user-1"));
    }

    @Test
    @DisplayName("GET /api/recommendations/radio/mood parses the mood case-insensitively")
    void shouldRecommendMoodRadio() throws Exception {
        SongDto song = new SongDto("s-mood-1", "Mellow", "Artist M", 200, "key", "img", null, null, null, null, false, "English", "Lofi", "Album", "India", "lrc", null, 10L, null);
        when(moodRadioService.recommendMood(eq(Mood.CHILL), any(), eq(15))).thenReturn(List.of(song));

        mockMvc.perform(get("/api/recommendations/radio/mood")
                        .param("mood", "Chill")
                        .param("count", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-mood-1"));
    }

    @Test
    @DisplayName("Authenticated requests forward userId on similar/radio/session and return requestId")
    void shouldForwardUserIdAndReturnRequestIdWhenAuthenticated() throws Exception {
        SongDto song = new SongDto("s-auth-1", "Auth Song", "Artist A", 200, "key", "img", null, null, null, null, false, "Hindi", "Pop", "Album", "India", "lrc", null, 10L, null);
        when(recommendationApiService.recommendSimilar("seed-1", "u-42", List.of("ex-1"), 5)).thenReturn(List.of(song));
        when(recommendationApiService.recommendRadio("seed-1", "u-42", List.of("ex-1"), 6)).thenReturn(List.of(song));
        when(recommendationApiService.recommendRadioSession("seed-1", "u-42", List.of("ex-1"), 7))
                .thenReturn(new RadioResponseDto(List.of(song), "tok-auth", "req-auth-1"));

        mockMvc.perform(get("/api/recommendations/similar/seed-1")
                        .requestAttr("userId", "u-42")
                        .param("excludeIds", "ex-1")
                        .param("count", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-auth-1"));

        mockMvc.perform(get("/api/recommendations/radio")
                        .requestAttr("userId", "u-42")
                        .param("seedSongId", "seed-1")
                        .param("excludeIds", "ex-1")
                        .param("count", "6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-auth-1"));

        mockMvc.perform(get("/api/recommendations/radio/session")
                        .requestAttr("userId", "u-42")
                        .param("seedSongId", "seed-1")
                        .param("excludeIds", "ex-1")
                        .param("count", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recommId").value("tok-auth"))
                .andExpect(jsonPath("$.requestId").value("req-auth-1"))
                .andExpect(jsonPath("$.songs[0].id").value("s-auth-1"));
    }
}
