package me.one_org.melody.Support;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import me.one_org.melody.Services.General.StateKv;

/**
 * Unit tests ke liye StateKv bina Redis ke: HashMap + expiry. TTL wala behaviour asli Valkey pe
 * AuthStateStoresIT me check hota hai; yahan sirf service logic.
 */
public class InMemoryStateKv extends StateKv {

    private record Entry(Object value, Instant expiresAt) {}

    private final Map<String, Entry> values = new HashMap<>();
    private final Map<String, Set<String>> sets = new HashMap<>();

    public InMemoryStateKv() {
        super(null);
    }

    @Override
    public void put(String key, Object value, Duration ttl) {
        if (ttl.isNegative() || ttl.isZero()) return;
        values.put(key, new Entry(value, Instant.now().plus(ttl)));
    }

    @Override
    public boolean putIfAbsent(String key, String value, Duration ttl) {
        if (ttl.isNegative() || ttl.isZero()) return false;
        if (exists(key)) return false;
        values.put(key, new Entry(value, Instant.now().plus(ttl)));
        return true;
    }

    @Override
    public <T> Optional<T> get(String key, Class<T> type) {
        Entry e = values.get(key);
        if (e == null || e.expiresAt().isBefore(Instant.now())) return Optional.empty();
        return Optional.of(type.cast(e.value()));
    }

    @Override
    public boolean exists(String key) {
        return get(key, Object.class).isPresent();
    }

    @Override
    public Duration ttl(String key) {
        Entry e = values.get(key);
        return e == null ? Duration.ZERO : Duration.between(Instant.now(), e.expiresAt());
    }

    @Override
    public void delete(String... keys) {
        for (String k : keys) {
            values.remove(k);
            sets.remove(k);
        }
    }

    @Override
    public void addToSet(String key, String member, Duration ttl) {
        sets.computeIfAbsent(key, k -> new HashSet<>()).add(member);
    }

    @Override
    public Set<String> members(String key) {
        return Set.copyOf(sets.getOrDefault(key, Set.of()));
    }

    @Override
    public void removeFromSet(String key, String member) {
        Set<String> s = sets.get(key);
        if (s != null) s.remove(member);
    }
}
