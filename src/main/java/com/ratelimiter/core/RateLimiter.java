package com.ratelimiter.core;

import com.ratelimiter.exception.RateLimitExceededException;

/**
 * Common interface for all rate-limiting algorithms, so they can be swapped at runtime.
 *
 * <p>All implementations are thread-safe: many client threads may call
 * {@link #allowRequest(String)} at the same time.
 */
public interface RateLimiter {

    /**
     * Decides whether one request from this user is allowed right now.
     * An allowed request is counted against the user's limit.
     *
     * @param userId the caller; must not be null or blank
     * @return true if the request is accepted (HTTP 200), false if rejected (HTTP 429)
     * @throws IllegalArgumentException if userId is null or blank
     */
    boolean allowRequest(String userId);

    /** Which algorithm this limiter uses. */
    AlgorithmType getType();

    /** Clears all per-user state, as if the limiter had just been created. */
    void reset();

    /** Human-readable algorithm name, e.g. "Token Bucket". */
    default String getName() {
        return getType().getDisplayName();
    }

    /**
     * Same as {@link #allowRequest(String)}, but throws instead of returning false.
     * Handy for callers that prefer exception-based flow.
     *
     * @throws RateLimitExceededException if the request is rejected
     */
    default void acquire(String userId) {
        if (!allowRequest(userId)) {
            throw new RateLimitExceededException(userId, getName());
        }
    }
}
