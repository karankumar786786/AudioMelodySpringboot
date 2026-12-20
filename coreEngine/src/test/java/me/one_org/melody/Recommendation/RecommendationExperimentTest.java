package me.one_org.melody.Recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RecommendationExperimentTest {

    @Test
    void assignsStableBucketsAcrossInstances() {
        RecommendationExperiment a = new RecommendationExperiment(50);
        RecommendationExperiment b = new RecommendationExperiment(50);

        for (int i = 0; i < 50; i++) {
            String uid = "user-" + i;
            assertThat(a.radioVariant(uid)).isEqualTo(b.radioVariant(uid));
        }
    }

    @Test
    void respectsKillSwitch100PercentAndAnonymousDefaults() {
        RecommendationExperiment off = new RecommendationExperiment(0);
        RecommendationExperiment full = new RecommendationExperiment(100);
        RecommendationExperiment half = new RecommendationExperiment(50);

        assertThat(off.radioVariant("user-1")).isEqualTo(RecommendationExperiment.VARIANT_CONTROL);
        assertThat(full.radioVariant("user-1")).isEqualTo(RecommendationExperiment.VARIANT_BANDIT);
        assertThat(full.radioVariant(null)).isEqualTo(RecommendationExperiment.VARIANT_CONTROL);
        assertThat(full.radioVariant("   ")).isEqualTo(RecommendationExperiment.VARIANT_CONTROL);
        assertThat(full.radioVariant("anonymous")).isEqualTo(RecommendationExperiment.VARIANT_CONTROL);
        assertThat(half.isBanditEnabled(RecommendationExperiment.VARIANT_BANDIT)).isTrue();
        assertThat(half.isBanditEnabled(RecommendationExperiment.VARIANT_CONTROL)).isFalse();
    }

    @Test
    void splitsTrafficRoughlyEvenlyAt50Percent() {
        RecommendationExperiment exp = new RecommendationExperiment(50);
        int treatment = 0;
        for (int i = 0; i < 400; i++) {
            if (RecommendationExperiment.VARIANT_BANDIT.equals(exp.radioVariant("listener-" + i))) {
                treatment++;
            }
        }
        assertThat(treatment).isBetween(140, 260);
    }
}
