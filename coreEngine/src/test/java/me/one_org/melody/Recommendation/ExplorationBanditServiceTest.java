package me.one_org.melody.Recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Enums.StatusEnum;

class ExplorationBanditServiceTest {

    private static Song song(String id, String artist) {
        return Song.builder().id(id).title("T " + id).artistName(artist).status(StatusEnum.ACTIVE).build();
    }

    @Test
    void slotCountScalesWithQueueLength() {
        assertThat(ExplorationBanditService.slotCountFor(4)).isZero();
        assertThat(ExplorationBanditService.slotCountFor(5)).isEqualTo(1);
        assertThat(ExplorationBanditService.slotCountFor(9)).isEqualTo(1);
        assertThat(ExplorationBanditService.slotCountFor(10)).isEqualTo(2);
    }

    @Test
    void injectsBanditSlotsAtIndices3And7WithoutTouchingOpenerOrRepeatingArtists() {
        ExplorationBanditService service = new ExplorationBanditService(null, Clock.fixed(Instant.now(), ZoneOffset.UTC));
        Song seed = song("seed", "Seed Artist");

        List<SongDto> exploit = IntStream.range(0, 10)
                .mapToObj(i -> SongDto.fromEntity(song("exp-" + i, "Exp Artist " + i)))
                .toList();
        List<Song> pool = List.of(
                song("dup-seed", "Seed Artist"),          // blocked: seed artist
                song("dup-exp", "Exp Artist 2"),          // blocked: artist already in queue
                song("ex-song", "Blocked Artist"),        // blocked: excluded ID
                song("niche-1", "Niche Artist 1"),        // eligible
                song("niche-2", "Niche Artist 2"),        // eligible
                song("niche-3", "Niche Artist 3")         // eligible
        );

        ExplorationBanditService.BanditInjection res = service.injectExploration(
                seed, exploit, pool, Set.of("ex-song"), 10, new Random(42L));

        assertThat(res.songs()).hasSize(10);
        assertThat(res.sources()).hasSize(10);
        // Slots 0, 1, 2 stay pure exploit
        assertThat(res.sources().subList(0, 3)).containsOnly(RecommendationExperiment.SOURCE_MMR);
        // Slots 3 and 7 hold exploration picks
        assertThat(res.sources().get(3)).isEqualTo(RecommendationExperiment.SOURCE_BANDIT);
        assertThat(res.sources().get(7)).isEqualTo(RecommendationExperiment.SOURCE_BANDIT);
        assertThat(res.songs().get(3).id()).startsWith("niche-");
        assertThat(res.songs().get(7).id()).startsWith("niche-");
        assertThat(res.songs()).extracting(SongDto::id).doesNotContain("dup-seed", "dup-exp", "ex-song");
    }

    @Test
    void degradesCleanlyWhenStatsQueryFailsOrPoolEmpty() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        org.mockito.Mockito.doThrow(new RuntimeException("DB down"))
                .when(jdbc).query(anyString(), any(RowCallbackHandler.class));
        ExplorationBanditService service = new ExplorationBanditService(jdbc, Clock.fixed(Instant.now(), ZoneOffset.UTC));

        List<SongDto> exploit = IntStream.range(0, 5)
                .mapToObj(i -> SongDto.fromEntity(song("e-" + i, "A" + i))).toList();

        // Empty candidate pool returns unchanged exploit queue
        ExplorationBanditService.BanditInjection empty = service.injectExploration(null, exploit, List.of(), Set.of(), 5, new Random(1L));
        assertThat(empty.songs()).isEqualTo(exploit);
        assertThat(empty.sources()).containsOnly(RecommendationExperiment.SOURCE_MMR);

        // Failing stats query still injects using prior Beta(2, 2)
        ExplorationBanditService.BanditInjection withErr = service.injectExploration(
                null, exploit, List.of(song("niche", "Fresh")), Set.of(), 5, new Random(1L));
        assertThat(withErr.sources().get(3)).isEqualTo(RecommendationExperiment.SOURCE_BANDIT);
        assertThat(withErr.songs().get(3).id()).isEqualTo("niche");
    }

    @Test
    void exploresSameLanguageOnlyWhenQueueIsPureSeedLanguage() {
        ExplorationBanditService service = new ExplorationBanditService(null, Clock.fixed(Instant.now(), ZoneOffset.UTC));
        Song seed = Song.builder().id("seed").title("S").artistName("Seed").language("Hindi").status(StatusEnum.ACTIVE).build();
        List<SongDto> pureHindiQueue = IntStream.range(0, 5)
                .mapToObj(i -> SongDto.fromEntity(
                        Song.builder().id("h-" + i).title("H" + i).artistName("Artist " + i)
                                .language("Hindi").status(StatusEnum.ACTIVE).build()))
                .toList();
        Song englishCandidate = Song.builder().id("en-1").title("E1").artistName("Eng Artist")
                .language("English").status(StatusEnum.ACTIVE).build();

        // No Hindi candidate available -> must NOT replace a Hindi slot with an English song
        ExplorationBanditService.BanditInjection kept = service.injectExploration(
                seed, pureHindiQueue, List.of(englishCandidate), Set.of(), 5, new Random(7L));
        assertThat(kept.songs()).isEqualTo(pureHindiQueue);
        assertThat(kept.sources()).containsOnly(RecommendationExperiment.SOURCE_MMR);

        // Once a Hindi candidate exists, it IS selected over the English candidate
        Song hindiCandidate = Song.builder().id("hi-niche").title("HN").artistName("New Hindi Artist")
                .language("hindi").status(StatusEnum.ACTIVE).build();
        ExplorationBanditService.BanditInjection injected = service.injectExploration(
                seed, pureHindiQueue, List.of(englishCandidate, hindiCandidate), Set.of(), 5, new Random(7L));
        assertThat(injected.sources().get(3)).isEqualTo(RecommendationExperiment.SOURCE_BANDIT);
        assertThat(injected.songs().get(3).id()).isEqualTo("hi-niche");
    }
}
