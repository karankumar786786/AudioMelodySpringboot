package me.one_org.melody.Services.Authentication;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Enums.PurposeEnum;

/**
 * App login ke OTPs (table user_otps, V22). Pehle Redis me the - ab Redis sirf cache hai.
 * OTP kabhi seedha save nahi hota: sirf SHA-256 hash. get() jo OtpDataDto deta hai uska otp() = hash,
 * isliye check hamesha matches() se karo. tempToken save nahi hota (wo HMAC se khud verify hota hai).
 */
@Component
public class OtpStore {

    private final JdbcClient jdbc;

    public OtpStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Naya OTP (pichla hata ke), attempts 0 se. */
    public void set(String email, OtpDataDto data, Duration ttl) {
        jdbc.sql("DELETE FROM user_otps WHERE email = :e").param("e", email).update();
        jdbc.sql("""
                INSERT INTO user_otps (email, otp_hash, user_name, purpose, failed_attempts, expires_at)
                VALUES (:e, :h, :n, :p, :a, :x)
                """).param("e", email).param("h", hash(data.otp())).param("n", data.userName())
                .param("p", data.Purpose() == null ? PurposeEnum.LOGIN.name() : data.Purpose().name())
                .param("a", data.attempts()).param("x", OffsetDateTime.now(ZoneOffset.UTC).plus(ttl)).update();
    }

    /** Abhi valid OTP; otp() me hash aata hai. */
    public Optional<OtpDataDto> get(String email) {
        return jdbc.sql("SELECT * FROM user_otps WHERE email = :e AND expires_at > now()").param("e", email)
                .query((rs, i) -> new OtpDataDto(rs.getString("otp_hash"), null, rs.getString("email"),
                        rs.getString("user_name"), PurposeEnum.valueOf(rs.getString("purpose")), rs.getInt("failed_attempts")))
                .optional();
    }

    public void setAttempts(String email, int attempts) {
        jdbc.sql("UPDATE user_otps SET failed_attempts = :a WHERE email = :e").param("a", attempts).param("e", email).update();
    }

    public void delete(String email) {
        jdbc.sql("DELETE FROM user_otps WHERE email = :e").param("e", email).update();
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
