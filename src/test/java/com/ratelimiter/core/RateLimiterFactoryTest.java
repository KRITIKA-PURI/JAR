package com.ratelimiter.core;

import com.ratelimiter.exception.InvalidConfigException;
import com.ratelimiter.exception.RateLimitExceededException;
import com.ratelimiter.testutil.MutableClock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimiterFactoryTest {

    private final RateLimiterSettings settings = new RateLimiterSettings(3, 10, 4, 1.0, 5, 1.0);

    @Test
    void createsTheRightImplementationWithTheRightSettings() {
        MutableClock clock = new MutableClock();

        FixedWindowLimiter fixed = assertInstanceOf(FixedWindowLimiter.class,
                RateLimiterFactory.create(AlgorithmType.FIXED, settings, clock));
        assertEquals(3, fixed.getMaxRequests());

        SlidingWindowLimiter sliding = assertInstanceOf(SlidingWindowLimiter.class,
                RateLimiterFactory.create(AlgorithmType.SLIDING, settings, clock));
        assertEquals(10, sliding.getWindow().toSeconds());

        TokenBucketLimiter token = assertInstanceOf(TokenBucketLimiter.class,
                RateLimiterFactory.create(AlgorithmType.TOKEN, settings, clock));
        assertEquals(4, token.getCapacity());

        LeakyBucketLimiter leaky = assertInstanceOf(LeakyBucketLimiter.class,
                RateLimiterFactory.create(AlgorithmType.LEAKY, settings, clock));
        assertEquals(5, leaky.getCapacity());
    }

    @ParameterizedTest
    @EnumSource(AlgorithmType.class)
    void eachNewLimiterStartsWithFreshState(AlgorithmType type) {
        MutableClock clock = new MutableClock();
        RateLimiter first = RateLimiterFactory.create(type, settings, clock);
        while (first.allowRequest("alice")) {
            // use up alice's allowance (at most 5 with these settings, clock is frozen)
        }
        assertFalse(first.allowRequest("alice"));

        // Switching algorithm at runtime = creating a new limiter: alice starts over.
        RateLimiter second = RateLimiterFactory.create(type, settings, clock);
        assertNotSame(first, second);
        assertTrue(second.allowRequest("alice"));
        assertEquals(type, second.getType());
    }

    @ParameterizedTest
    @EnumSource(AlgorithmType.class)
    void acquireThrowsWhenLimitIsExceeded(AlgorithmType type) {
        RateLimiter limiter = RateLimiterFactory.create(type, settings, new MutableClock());
        while (limiter.allowRequest("alice")) {
            // drain
        }
        RateLimitExceededException e = assertThrows(RateLimitExceededException.class, () -> limiter.acquire("alice"));
        assertEquals("alice", e.getUserId());
        assertEquals(type.getDisplayName(), e.getAlgorithm());
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThrows(InvalidConfigException.class, () -> new RateLimiterSettings(0, 1, 1, 1, 1, 1));
        assertThrows(InvalidConfigException.class, () -> new RateLimiterSettings(1, 1, 1, Double.NaN, 1, 1));
    }

    @Test
    void algorithmKeysAreParsedCaseInsensitively() {
        assertEquals(AlgorithmType.SLIDING, AlgorithmType.fromKey("  Sliding "));
        InvalidConfigException e = assertThrows(InvalidConfigException.class, () -> AlgorithmType.fromKey("random"));
        assertTrue(e.getMessage().contains("fixed, sliding, token, leaky"));
    }
}
