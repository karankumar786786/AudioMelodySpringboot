package me.one_org.melody.Services.Authentication;

import java.time.Duration;

import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;

import me.one_org.melody.Services.General.StateKv;

/**
 * Logout kiye access tokens ki blacklist: Redis key "state:revoked:{jti}", TTL = token me jitna time bacha hai.
 *
 * <p>JWT khud expire hone tak valid rehta hai; logout pe use turant band karne ke liye jti yahan aata hai.
 * Har request pe ek Redis lookup (sab servers pe turant, koi local cache nahi). Redis na mile to exception:
 * request fail hoti hai, logout hua token chalta nahi (sessions bhi Redis me hain, to login waise bhi ruka hai).
 */
@Service
@Slf4j
public class TokenBlacklistService {

    private final StateKv kv;

    public TokenBlacklistService(StateKv kv) {
        this.kv = kv;
    }

    /** jti ko bache hue time (remainingTtl) ke liye blacklist me daalo. */
    public void blacklistToken(String jti, Duration remainingTtl) {
        if (jti == null || jti.isBlank()) return;
        if (remainingTtl == null || remainingTtl.isNegative() || remainingTtl.isZero()) return;
        kv.put("revoked:" + jti, true, remainingTtl);
        log.info("Access token with jti [{}] blacklisted for {} seconds", jti, remainingTtl.getSeconds());
    }

    /** Kya ye token logout ho chuka hai? */
    public boolean isBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) return false;
        return kv.exists("revoked:" + jti);
    }
}
