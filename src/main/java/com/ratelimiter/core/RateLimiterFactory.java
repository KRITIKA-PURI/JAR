package com.ratelimiter.core;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Creates rate limiters by algorithm type.
 *
 * <p>Every call returns a brand-new limiter with its own empty store, so switching
 * algorithm at runtime always starts from fresh state.
 */
public final class RateLimiterFactory {

    private static final Logger LOG = Logger.getLogger(RateLimiterFactory.class.getName());

    private RateLimiterFactory() {
        // static factory only
    }

    /** Creates a limiter that uses the real system clock. */
    public static RateLimiter create(AlgorithmType type, RateLimiterSettings settings) {
        return create(type, settings, Clock.systemUTC());
    }

    /** Creates a limiter with the given clock (tests pass a controllable clock). */
    public static RateLimiter create(AlgorithmType type, RateLimiterSettings settings, Clock clock) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(settings, "settings must not be null");
        Objects.requireNonNull(clock, "clock must not be null");

        RateLimiter limiter = switch (type) {
            case FIXED -> new FixedWindowLimiter(settings.maxRequests(),
                    Duration.ofSeconds(settings.windowSeconds()), clock);
            case SLIDING -> new SlidingWindowLimiter(settings.maxRequests(),
                    Duration.ofSeconds(settings.windowSeconds()), clock);
            case TOKEN -> new TokenBucketLimiter(settings.tokenCapacity(),
                    settings.tokenRefillPerSecond(), clock);
            case LEAKY -> new LeakyBucketLimiter(settings.leakyCapacity(),
                    settings.leakPerSecond(), clock);
        };
        LOG.info(() -> "Created rate limiter: " + limiter);
        return limiter;
    }
}
