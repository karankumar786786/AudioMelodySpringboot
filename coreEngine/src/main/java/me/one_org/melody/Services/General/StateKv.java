package me.one_org.melody.Services.General;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Thodi der wali state Redis (Aiven Valkey) me: OTP, login sessions, logout list, playback progress.
 * Har key "state:" se shuru hoti hai aur apne TTL pe khud mit jaati hai - koi cleanup job nahi.
 *
 * <p>Cache (v4:...) se alag: ye data cache nahi, asli state hai. Redis na mile to exception upar jaata hai
 * (login / refresh fail), chupchaap "nahi mila" nahi - warna logout hua token bhi chal jaata.
 * Values JSON me, sirf hash rakhte hain (OTP / token kabhi seedhe nahi).
 */
@Component
public class StateKv {

    static final String PREFIX = "state:";

    private final StringRedisTemplate redis;
    private final JsonMapper json = JsonMapper.builder().build();

    public StateKv(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Value JSON me, ttl ke saath (ttl 0 ya kam ho to kuch nahi likhte). */
    public void put(String key, Object value, Duration ttl) {
        if (ttl.isNegative() || ttl.isZero()) return;
        redis.opsForValue().set(PREFIX + key, json.writeValueAsString(value), ttl);
    }

    /** Atomic SET NX PX lock helper; returns true if the key was newly set. */
    public boolean putIfAbsent(String key, String value, Duration ttl) {
        if (ttl.isNegative() || ttl.isZero()) return false;
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(PREFIX + key, value, ttl));
    }

    public <T> Optional<T> get(String key, Class<T> type) {
        String raw = redis.opsForValue().get(PREFIX + key);
        return raw == null ? Optional.empty() : Optional.of(json.readValue(raw, type));
    }

    public boolean exists(String key) {
        return Boolean.TRUE.equals(redis.hasKey(PREFIX + key));
    }

    /** Bacha hua TTL (key na ho to zero). */
    public Duration ttl(String key) {
        Long seconds = redis.getExpire(PREFIX + key);
        return seconds == null || seconds <= 0 ? Duration.ZERO : Duration.ofSeconds(seconds);
    }

    public void delete(String... keys) {
        if (keys.length == 0) return;
        redis.delete(java.util.Arrays.stream(keys).map(k -> PREFIX + k).toList());
    }

    /** Set me member jodo; set ka TTL kam se kam itna (lambi expiry waala member bhi tike). */
    public void addToSet(String key, String member, Duration ttl) {
        redis.opsForSet().add(PREFIX + key, member);
        if (ttl(key).compareTo(ttl) < 0) redis.expire(PREFIX + key, ttl);
    }

    public Set<String> members(String key) {
        Set<String> m = redis.opsForSet().members(PREFIX + key);
        return m == null ? Set.of() : m;
    }

    public void removeFromSet(String key, String member) {
        redis.opsForSet().remove(PREFIX + key, member);
    }
}
