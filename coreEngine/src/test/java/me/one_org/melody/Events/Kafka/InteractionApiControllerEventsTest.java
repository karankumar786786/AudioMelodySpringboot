package me.one_org.melody.Events.Kafka;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import me.one_org.melody.Controllers.Api.InteractionApiController;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Exceptions.GlobalExceptionHandler;
import me.one_org.melody.Recommendation.AudioProfile;
import me.one_org.melody.Recommendation.SessionTasteStore;
import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Services.Api.InteractionApiService;
import me.one_org.melody.Utils.CurrentUserTestArgumentResolver;

/**
 * Unit test: InteractionApiControllerEvents ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
class InteractionApiControllerEventsTest {

    private final InteractionApiService service = mock(InteractionApiService.class);
    private final TelemetryProducer telemetry = mock(TelemetryProducer.class);

    private MockMvc mvc() {
        EventsProperties props = new EventsProperties(null, null, 0, 0, null, 0, null);
        InteractionApiController controller =
                new InteractionApiController(service, telemetry, new TelemetryRateLimiter(props));
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new CurrentUserTestArgumentResolver())
                .build();
    }

    private static final String PLAY = "{\"songId\":\"song-1\",\"percentage\":0.85,\"durationMs\":180000}";

    @Test
    void playSendsTheEventAndAnswers202() throws Exception {
        mvc().perform(post("/api/interaction/play").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content(PLAY))
                .andExpect(status().isAccepted());

        verify(telemetry).play(org.mockito.ArgumentMatchers.eq("u-1"), org.mockito.ArgumentMatchers.eq("song-1"), org.mockito.ArgumentMatchers.eq(0.85), org.mockito.ArgumentMatchers.eq(180000L), any(ListenDetail.class));
    }

    @Test
    void kafkaOutageAnswers503SoTheAppRetries() throws Exception {
        org.mockito.Mockito.doThrow(new EventsUnavailableException("down", null))
                .when(telemetry).skip("u-1", "song-1", null);

        mvc().perform(post("/api/interaction/skip").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"songId\":\"song-1\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void batchIsAccepted() throws Exception {
        when(telemetry.batch(anyString(), any())).thenReturn(2);

        mvc().perform(post("/api/interaction/batch").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"events\":[{\"type\":\"play\",\"songId\":\"s1\",\"percentage\":1.0},{\"type\":\"skip\",\"songId\":\"s2\"}]}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(2));
    }

    @Test
    void updatesSessionTasteStoreForPlaySkipDislikeAndBatch() throws Exception {
        SessionTasteStore sessionStore = mock(SessionTasteStore.class);
        SongsRepository songsRepo = mock(SongsRepository.class);
        Song song1 = Song.builder().id("song-1").artistName("Arijit Singh").tempo(120.0).energy(0.7).valence(0.6).danceability(0.7).build();
        Song song2 = Song.builder().id("song-2").artistName("Atif Aslam").build();
        when(songsRepo.findById("song-1")).thenReturn(Optional.of(song1));
        when(songsRepo.findById("song-2")).thenReturn(Optional.of(song2));

        EventsProperties props = new EventsProperties(null, null, 0, 0, null, 0, null);
        InteractionApiController controller = new InteractionApiController(
                service, telemetry, new TelemetryRateLimiter(props), sessionStore, songsRepo, Runnable::run);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new CurrentUserTestArgumentResolver())
                .build();

        mvc.perform(post("/api/interaction/play").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content(PLAY))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/interaction/skip").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"songId\":\"song-2\",\"positionMs\":4000}"))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/interaction/dislike").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"songId\":\"song-2\"}"))
                .andExpect(status().isAccepted());

        when(telemetry.batch(anyString(), any())).thenReturn(2);
        mvc.perform(post("/api/interaction/batch").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"events\":[{\"type\":\"play\",\"songId\":\"song-1\",\"percentage\":0.9},{\"type\":\"skip\",\"songId\":\"song-2\",\"positionMs\":3000}]}"))
                .andExpect(status().isAccepted());

        verify(sessionStore).recordPlay("u-1", "song-1", "Arijit Singh", 0.85, AudioProfile.of(song1));
        verify(sessionStore).recordPlay("u-1", "song-1", "Arijit Singh", 0.9, AudioProfile.of(song1));
        verify(sessionStore).recordSkip("u-1", "song-2", "Atif Aslam", 4000L);
        verify(sessionStore).recordSkip("u-1", "song-2", "Atif Aslam", 3000L);
        verify(sessionStore).recordDislike("u-1", "song-2", "Atif Aslam");
    }

    @Test
    void batchIgnoresUnknownOrBlankEventsAndAnonymousDislikeSkipsSessionStore() throws Exception {
        SessionTasteStore sessionStore = mock(SessionTasteStore.class);
        SongsRepository songsRepo = mock(SongsRepository.class);
        EventsProperties props = new EventsProperties(null, null, 0, 0, null, 0, null);
        InteractionApiController controller = new InteractionApiController(
                service, telemetry, new TelemetryRateLimiter(props), sessionStore, songsRepo, Runnable::run);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new CurrentUserTestArgumentResolver())
                .build();

        // Anonymous dislike is accepted without touching sessionStore
        mvc.perform(post("/api/interaction/dislike")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"songId\":\"song-1\"}"))
                .andExpect(status().isAccepted());
        // Anonymous skip requires login (401)
        mvc.perform(post("/api/interaction/skip")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"songId\":\"song-1\"}"))
                .andExpect(status().isUnauthorized());
        // Unknown type or blank songId in batch must not touch sessionStore
        when(telemetry.batch(anyString(), any())).thenReturn(2);
        mvc.perform(post("/api/interaction/batch").requestAttr("userId", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"events\":[{\"type\":\"search-click\",\"entityId\":\"a1\"},{\"type\":\"play\",\"songId\":\"   \"}]}"))
                .andExpect(status().isAccepted());

        org.mockito.Mockito.verifyNoInteractions(sessionStore);
    }

}
