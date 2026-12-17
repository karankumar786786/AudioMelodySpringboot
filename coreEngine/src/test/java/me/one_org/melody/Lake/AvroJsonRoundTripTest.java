package me.one_org.melody.Lake;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.ListenRange;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SeekMove;
import tools.jackson.databind.json.JsonMapper;

/** Archiver jo JSON likhta hai, hourly job usse wahi Avro event wapas bana paaye. */
class AvroJsonRoundTripTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void aFullPlayEventSurvivesTheLakeAndBack() {
        Instant t = Instant.parse("2026-12-17T10:15:30.123Z");
        PlayEvent original = PlayEvent.newBuilder()
                .setMeta(EventIds.meta("e1", t, t.plusSeconds(1), "web"))
                .setUserId("u1").setSongId("s1").setListenedRatio(0.93).setDurationMs(200_000L)
                .setRanges(List.of(new ListenRange(0L, 120_000L), new ListenRange(150_000L, 200_000L)))
                .setSeeks(List.of(new SeekMove(120_000L, 150_000L)))
                .setExitMs(200_000L).setQuality("320kbps").setPlatform("web").setRebufferCount(2).build();

        // Disk pe JSON text jaata hai, to numbers Integer/Long ban ke lautte hain - wahi test karo
        String line = JSON.writeValueAsString(AvroJson.toMap(original));
        Map<String, Object> parsed = JSON.readValue(line, Map.class);

        assertThat(AvroJson.fromMap("PlayEvent", parsed)).isEqualTo(original);
    }

    @Test
    void anUnknownTypeIsNullNotAnError() {
        assertThat(AvroJson.fromMap("SomethingNew", Map.of())).isNull();
        assertThat(AvroJson.fromMap("../../etc", Map.of())).isNull();
    }
}
