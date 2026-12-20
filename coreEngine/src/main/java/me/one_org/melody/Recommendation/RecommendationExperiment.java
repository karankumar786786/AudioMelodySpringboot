package me.one_org.melody.Recommendation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Deterministic A/B experiment bucketing for recommendation algorithms.
 * Uses SHA-256 of {@code "exp:" + userId} so a listener stays in the same bucket
 * across restarts, containers, and JVMs (never uses JVM-local String.hashCode).
 *
 * <ul>
 *   <li>Control: {@code mmr_v1} (pure MMR + cooldown)</li>
 *   <li>Treatment: {@code mmr_bandit_v2} (MMR + cooldown + Thompson Sampling exploration slots)</li>
 * </ul>
 * Setting {@code melody.recommendations.bandit-traffic-pct=0} acts as an instant kill-switch.
 */
@Component
public class RecommendationExperiment {

    public static final String VARIANT_CONTROL = RecommendationFeedbackService.ALGO_RADIO_MMR; // "mmr_v1"
    public static final String VARIANT_BANDIT = "mmr_bandit_v2";
    public static final String SOURCE_BANDIT = "explore_bandit";
    public static final String SOURCE_MMR = "mmr_hybrid";
    public static final String SOURCE_HYBRID = "hybrid";

    private final int banditTrafficPct;

    @Autowired
    public RecommendationExperiment(
            @Value("${melody.recommendations.bandit-traffic-pct:50}") int banditTrafficPct) {
        this.banditTrafficPct = Math.max(0, Math.min(100, banditTrafficPct));
    }

    public int banditTrafficPct() {
        return banditTrafficPct;
    }

    /** Returns the algorithm version assigned to this user for radio queue A/B testing. */
    public String radioVariant(String userId) {
        if (banditTrafficPct <= 0 || userId == null || userId.isBlank()
                || "anonymous".equalsIgnoreCase(userId.trim())) {
            return VARIANT_CONTROL;
        }
        if (banditTrafficPct >= 100) {
            return VARIANT_BANDIT;
        }
        return bucket(userId.trim()) < banditTrafficPct ? VARIANT_BANDIT : VARIANT_CONTROL;
    }

    public boolean isBanditEnabled(String algorithmVersion) {
        return VARIANT_BANDIT.equals(algorithmVersion);
    }

    /** Stable bucket in {@code [0, 99]} via SHA-256. */
    static int bucket(String userId) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(("rec-exp-v1:" + userId).getBytes(StandardCharsets.UTF_8));
            int value = ((hash[0] & 0xFF) << 24)
                    | ((hash[1] & 0xFF) << 16)
                    | ((hash[2] & 0xFF) << 8)
                    | (hash[3] & 0xFF);
            return Math.floorMod(value, 100);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
