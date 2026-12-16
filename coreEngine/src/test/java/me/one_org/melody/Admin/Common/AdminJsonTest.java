package me.one_org.melody.Admin.Common;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** jsonb parsing aur timestamps (Django jaisa format). */
class AdminJsonTest {

    /** Driver ka PGobject toString() me JSON text deta hai - wahi nakal. */
    record FakePgObject(String value) {
        @Override public String toString() { return value; }
    }

    @Test
    void jsonbBecomesAMapNotTheDriverObject() {
        assertThat(AdminJson.jsonb(new FakePgObject("{\"tempo\": 92.5, \"key\": 4}")))
                .isEqualTo(Map.of("tempo", 92.5, "key", 4));
        assertThat(AdminJson.jsonb(null)).isNull();
        assertThat(AdminJson.jsonb(new FakePgObject("null"))).isNull();
        assertThat(AdminJson.job(Map.of("audio_features", new FakePgObject("{\"energy\": 0.4}"))).get("audioFeatures"))
                .isEqualTo(Map.of("energy", 0.4));
    }

    @Test
    void timestampsMatchDjango() {
        Timestamp t = Timestamp.valueOf("2026-11-20 10:00:00.123");
        assertThat(AdminJson.seconds(t)).isEqualTo("2026-11-20T10:00:00");
        assertThat(AdminJson.iso(t)).isEqualTo("2026-11-20T10:00:00.123");
        assertThat(AdminJson.isoTz(t.toLocalDateTime())).isEqualTo("2026-11-20T10:00:00.123+00:00");
    }
}
