package com.ratelimiter.core;

import com.ratelimiter.exception.InvalidConfigException;
import com.ratelimiter.testutil.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenBucketLimiterTest {

    private MutableClock clock;
    private TokenBucketLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        limiter = new TokenBucketLimiter(10, 2.0, clock); // 10 tokens max, 2 tokens per second
    }

    @Test
    void acceptsRequestsWithinCapacity() {
        for (int i = 0; i < 10; i++) {
            assertTrue(limiter.allowRequest("alice"));
        }
    }

    @Test
    void rejectsWhenBucketIsEmpty() {
        TestHelpers.send(limiter, "alice", 10);
        assertFalse(limiter.allowRequest("alice"));
    }

    @Test
    void recoversAtTheRefillRate() {
        TestHelpers.send(limiter, "alice", 10);

        clock.advance(Duration.ofMillis(499)); // 0.998 tokens: not enough yet
        assertFalse(limiter.allowRequest("alice"));

        clock.advanceMillis(1);                // now a full token
        assertTrue(limiter.allowRequest("alice"));
        assertFalse(limiter.allowRequest("alice"));

        clock.advance(Duration.ofSeconds(2));  // 4 more tokens
        assertEquals(4, TestHelpers.countAccepted(limiter, "alice", 10));
    }

    @Test
    void partialTokensAreNotLost() {
        TestHelpers.send(limiter, "alice", 10);
        clock.advance(Duration.ofMillis(250));      // 0.5 token
        assertFalse(limiter.allowRequest("alice"));
        clock.advance(Duration.ofMillis(250));      // another 0.5 -> 1 whole token
        assertTrue(limiter.allowRequest("alice"));
    }

    @Test
    void fullBucketAllowsBurstUpToCapacity() {
        // A brand-new user starts full: a burst of 10 at the same instant all pass.
        assertEquals(10, TestHelpers.countAccepted(limiter, "alice", 25));
    }

    @Test
    void longIdleRefillsOnlyUpToCapacity() {
        TestHelpers.send(limiter, "alice", 10);
        clock.advance(Duration.ofHours(1)); // would be 7200 tokens without the cap
        assertEquals(10, TestHelpers.countAccepted(limiter, "alice", 50),
                "after a long idle the burst is still capped at capacity");
    }

    @Test
    void rejectsBadArguments() {
        assertThrows(InvalidConfigException.class, () -> new TokenBucketLimiter(0, 1.0, clock));
        assertThrows(InvalidConfigException.class, () -> new TokenBucketLimiter(5, 0.0, clock));
        assertThrows(InvalidConfigException.class, () -> new TokenBucketLimiter(5, Double.NaN, clock));
    }
}
