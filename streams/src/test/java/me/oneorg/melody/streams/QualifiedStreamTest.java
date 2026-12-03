package me.oneorg.melody.streams;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import me.oneorg.melody.streams.config.QualifiedStream;

/** Unit test: QualifiedStream ka 30 second rule. */
class QualifiedStreamTest {

    @Test
    void thirtySecondRule() {
        assertThat(QualifiedStream.qualifies(0.6, 20_000L)).isTrue();
        assertThat(QualifiedStream.qualifies(0.4, 20_000L)).isFalse();
        assertThat(QualifiedStream.qualifies(0.2, null)).isTrue();    // maane hue 180 s me se 36 s
        assertThat(QualifiedStream.qualifies(0.1, null)).isFalse();
    }
}
