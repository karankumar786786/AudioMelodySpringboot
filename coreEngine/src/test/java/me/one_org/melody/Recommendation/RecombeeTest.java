package me.one_org.melody.Recommendation;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.recombee.api_client.RecombeeClient;
import com.recombee.api_client.api_requests.RecommendItemsToItem;
import com.recombee.api_client.api_requests.RecommendItemsToUser;
import com.recombee.api_client.api_requests.Request;
import com.recombee.api_client.api_requests.SetItemValues;
import com.recombee.api_client.bindings.Recommendation;
import com.recombee.api_client.bindings.RecommendationResponse;

import me.one_org.melody.Dto.Controllers.Api.RadioResponseDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Entity.SongMetadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit test: Recombee ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class RecombeeTest {

    @Mock
    private RecombeeClient recombeeClient;

    @InjectMocks
    private Recombee recombee;

    @Test
    @DisplayName("Should save Song with totalStreams in Recombee")
    void shouldSaveSongWithTotalStreams() throws Exception {
        SongMetadata metadata = SongMetadata.builder()
                .id("meta-10")
                .totalStreams(1200L)
                .build();

        Song song = Song.builder()
                .id("song-10")
                .title("Imagine")
                .artistName("John Lennon")
                .language("English")
                .genre("Rock")
                .songMetadata(metadata)
                .build();

        recombee.saveSong(song);

        ArgumentCaptor<Request> captor = ArgumentCaptor.forClass(Request.class);
        verify(recombeeClient).send(captor.capture());

        assertThat(captor.getValue()).isInstanceOf(SetItemValues.class);
        SetItemValues setItemValues = (SetItemValues) captor.getValue();
        assertThat(setItemValues.getItemId()).isEqualTo("song-10");
    }

    @Test
    @DisplayName("recommendForUserWithAudioAndId sets home_for_you scenario and returns recommId + audio profiles")
    void shouldReturnRecommIdAndScenarioForUser() throws Exception {
        Recommendation hit = mock(Recommendation.class);
        when(hit.getId()).thenReturn("s-1");
        when(hit.getValues()).thenReturn(Map.of("tempo", 120.0, "energy", 0.7, "valence", 0.5, "danceability", 0.6));
        RecommendationResponse resp = new RecommendationResponse("rec-user-42", new Recommendation[]{hit}, 1);
        when(recombeeClient.send(any(RecommendItemsToUser.class))).thenReturn(resp);

        Recombee.UserRecsResult result = recombee.recommendForUserWithAudioAndId("u-1", 5);

        assertThat(result.recommId()).isEqualTo("rec-user-42");
        assertThat(result.items()).containsKey("s-1");
        assertThat(result.items().get("s-1")).isEqualTo(new AudioProfile(120.0, 0.7, 0.5, 0.6));

        ArgumentCaptor<RecommendItemsToUser> captor = ArgumentCaptor.forClass(RecommendItemsToUser.class);
        verify(recombeeClient).send(captor.capture());
        assertThat(captor.getValue().getScenario()).isEqualTo("home_for_you");
        assertThat(captor.getValue().getUserId()).isEqualTo("u-1");
        assertThat(captor.getValue().getBooster()).isNull();
    }

    @Test
    @DisplayName("recommendRadioWithRecommId forwards userId + scenario, skips booster, and filters seed/excludes")
    void shouldForwardUserAndScenarioWithoutBoosterForRadio() throws Exception {
        Recommendation seedHit = mock(Recommendation.class);
        when(seedHit.getId()).thenReturn("seed-1");
        Recommendation excludedHit = mock(Recommendation.class);
        when(excludedHit.getId()).thenReturn("ex-1");
        Recommendation validHit = mock(Recommendation.class);
        when(validHit.getId()).thenReturn("s-ok");
        when(validHit.getValues()).thenReturn(Map.of("title", "Good Song", "status", "ACTIVE"));

        RecommendationResponse resp = new RecommendationResponse(
                "rec-radio-9", new Recommendation[]{seedHit, excludedHit, validHit}, 3);
        when(recombeeClient.send(any(RecommendItemsToItem.class))).thenReturn(resp);

        RadioResponseDto dto = recombee.recommendRadioWithRecommId(
                "seed-1", "u-7", "radio_queue", List.of("ex-1"), 5);

        assertThat(dto.recommId()).isEqualTo("rec-radio-9");
        assertThat(dto.songs()).extracting(me.one_org.melody.Dto.Controllers.Api.SongDto::id)
                .containsExactly("s-ok");

        ArgumentCaptor<RecommendItemsToItem> captor = ArgumentCaptor.forClass(RecommendItemsToItem.class);
        verify(recombeeClient).send(captor.capture());
        assertThat(captor.getValue().getTargetUserId()).isEqualTo("u-7");
        assertThat(captor.getValue().getScenario()).isEqualTo("radio_queue");
        assertThat(captor.getValue().getBooster()).isNull();
    }
}
