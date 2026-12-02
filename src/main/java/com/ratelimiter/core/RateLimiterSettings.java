package com.ratelimiter.core;

import com.ratelimiter.exception.InvalidConfigException;

/**
 * All the numbers any of the four algorithms might need, in one immutable object.
 * Each algorithm only reads the fields relevant to it.
 *
 * @param maxRequests          fixed/sliding window: requests allowed per window
 * @param windowSeconds        fixed/sliding window: window length in seconds
 * @param tokenCapacity        token bucket: bucket size (largest burst)
 * @param tokenRefillPerSecond token bucket: tokens added per second
 * @param leakyCapacity        leaky bucket: queue size
 * @param leakPerSecond        leaky bucket: requests processed per second
 */
public record RateLimiterSettings(int maxRequests,
                                  int windowSeconds,
                                  int tokenCapacity,
                                  double tokenRefillPerSecond,
                                  int leakyCapacity,
                                  double leakPerSecond) {

    public static final int DEFAULT_MAX_REQUESTS = 10;
    public static final int DEFAULT_WINDOW_SECONDS = 1;
    public static final int DEFAULT_TOKEN_CAPACITY = 10;
    public static final double DEFAULT_TOKEN_REFILL_PER_SECOND = 10.0;
    public static final int DEFAULT_LEAKY_CAPACITY = 10;
    public static final double DEFAULT_LEAK_PER_SECOND = 10.0;

    /** Validates every value when the record is created. */
    public RateLimiterSettings {
        checkPositive(maxRequests, "maxRequests");
        checkPositive(windowSeconds, "windowSeconds");
        checkPositive(tokenCapacity, "tokenCapacity");
        checkPositive(tokenRefillPerSecond, "tokenRefillPerSecond");
        checkPositive(leakyCapacity, "leakyCapacity");
        checkPositive(leakPerSecond, "leakPerSecond");
    }

    public static RateLimiterSettings defaults() {
        return new RateLimiterSettings(DEFAULT_MAX_REQUESTS, DEFAULT_WINDOW_SECONDS,
                DEFAULT_TOKEN_CAPACITY, DEFAULT_TOKEN_REFILL_PER_SECOND,
                DEFAULT_LEAKY_CAPACITY, DEFAULT_LEAK_PER_SECOND);
    }

    private static void checkPositive(double value, String name) {
        if (!(value > 0) || Double.isInfinite(value)) { // also rejects NaN
            throw new InvalidConfigException(name + " must be greater than 0, but was " + value);
        }
    }
}
