package com.ratelimiter.store;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * {@link RateLimitStore} backed by a {@link ConcurrentHashMap}.
 *
 * <p>ConcurrentHashMap makes each single operation thread-safe, and its
 * {@code computeIfAbsent} is atomic, which is exactly what {@link #getOrCreate} needs.
 * Note that this only protects the map itself: changes made <em>inside</em> a state
 * object are protected separately by the rate limiter (see AbstractRateLimiter).
 */
public class InMemoryRateLimitStore<K, V> implements RateLimitStore<K, V> {

    private final ConcurrentHashMap<K, V> map = new ConcurrentHashMap<>();

    @Override
    public Optional<V> get(K key) {
        return Optional.ofNullable(map.get(key));
    }

    @Override
    public V getOrCreate(K key, Function<? super K, ? extends V> factory) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(factory, "factory");
        return map.computeIfAbsent(key, factory);
    }

    @Override
    public void remove(K key) {
        map.remove(key);
    }

    @Override
    public void clear() {
        map.clear();
    }

    @Override
    public int size() {
        return map.size();
    }

    @Override
    public Set<K> keys() {
        return Set.copyOf(map.keySet());
    }
}
