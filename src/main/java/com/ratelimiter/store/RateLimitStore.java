package com.ratelimiter.store;

import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Holds per-key algorithm state (for example one state object per user).
 *
 * <p>Keeping state behind this interface separates "where state lives" from
 * "how an algorithm uses it", so a different store could be plugged in later
 * without touching the algorithms.
 *
 * <p>Implementations must be safe to call from many threads at once.
 *
 * @param <K> key type (the user id)
 * @param <V> state type (depends on the algorithm)
 */
public interface RateLimitStore<K, V> {

    /** Returns the state for this key, if there is one. */
    Optional<V> get(K key);

    /**
     * Returns the existing state for this key, or creates it with {@code factory}.
     * This must be atomic: if two threads ask for a new key at the same moment,
     * both must get the same state object.
     */
    V getOrCreate(K key, Function<? super K, ? extends V> factory);

    /** Removes the state for one key. */
    void remove(K key);

    /** Removes all state. */
    void clear();

    /** Number of keys currently stored. */
    int size();

    /** A snapshot of the keys currently stored. */
    Set<K> keys();
}
