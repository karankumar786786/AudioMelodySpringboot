package me.one_org.melody.Admin.Auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Random tokens, 6-digit OTP aur SHA-256 hash (DB me sirf hash jaata hai). */
final class AdminTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private AdminTokens() {}

    /** URL-safe random token (32 bytes) prefix ke saath, jaise "sess_...". */
    static String random(String prefix) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 6 digit OTP (secure random). */
    static String otp() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Timing-safe string compare (API keys ke liye). */
    static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
