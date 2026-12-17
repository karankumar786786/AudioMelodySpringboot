package me.one_org.melody.Services.Authentication;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Component;

import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Enums.PurposeEnum;

import me.one_org.melody.Services.General.StateKv;

/**
 * App login ke OTPs: Redis key "state:otp:user:{email}", TTL 10 minute (apne aap mit jaata hai).
 * OTP kabhi seedha save nahi hota: sirf SHA-256 hash. get() jo OtpDataDto deta hai uska otp() = hash,
 * isliye check hamesha matches() se karo. tempToken save nahi hota (wo HMAC se khud verify hota hai).
 */
@Component
public class OtpStore {

    record Stored(String otpHash, String userName, String purpose, int attempts) {}

    private final StateKv kv;

    public OtpStore(StateKv kv) {
        this.kv = kv;
    }

    private static String key(String email) {
        return "otp:user:" + email;
    }

    /** Naya OTP (pichla hata ke), attempts 0 se. */
    public void set(String email, OtpDataDto data, Duration ttl) {
        String purpose = data.Purpose() == null ? PurposeEnum.LOGIN.name() : data.Purpose().name();
        kv.put(key(email), new Stored(hash(data.otp()), data.userName(), purpose, data.attempts()), ttl);
    }

    /** Abhi valid OTP; otp() me hash aata hai. */
    public Optional<OtpDataDto> get(String email) {
        return kv.get(key(email), Stored.class).map(s -> new OtpDataDto(s.otpHash(), null, email, s.userName(),
                PurposeEnum.valueOf(s.purpose()), s.attempts()));
    }

    /** Galat koshishein badlo, bacha hua TTL wahi rehta hai. */
    public void setAttempts(String email, int attempts) {
        Duration left = kv.ttl(key(email));
        kv.get(key(email), Stored.class).ifPresent(s ->
                kv.put(key(email), new Stored(s.otpHash(), s.userName(), s.purpose(), attempts), left));
    }

    public void delete(String email) {
        kv.delete(key(email));
    }

    /** Diya OTP is hash se milta hai? (constant time) */
    public static boolean matches(String storedHash, String otp) {
        if (storedHash == null || otp == null) return false;
        return MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.UTF_8), hash(otp).getBytes(StandardCharsets.UTF_8));
    }

    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
