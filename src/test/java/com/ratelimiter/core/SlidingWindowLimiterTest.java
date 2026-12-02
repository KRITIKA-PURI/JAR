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

class SlidingWindowLimiterTest {

    private MutableClock clock;
    private SlidingWindowLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        limiter = new SlidingWindowLimiter(5, Duration.ofSeconds(10), clock);
    }

    @Test
    void acceptsRequestsWithinLimit() {
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allowRequest("alice"));
        }
    }

    @Test
    void rejectsRequestsOverLimit() {
        TestHelpers.send(limiter, "alice", 5);
        assertFalse(limiter.allowRequest("alice"));
    }

    @Test
    void recoversOnceOldRequestsLeaveTheWindow() {
        TestHelpers.send(limiter, "alice", 5);

        clock.advance(Duration.ofMillis(9_999));
        assertFalse(limiter.allowRequest("alice"), "all 5 are still inside the window");

        clock.advanceMillis(1); // the 5 requests are now exactly 10 s old and expire
        assertEquals(5, TestHelpers.countAccepted(limiter, "alice", 10));
    }

    @Test
    void recoversGraduallyAsEachRequestExpires() {
        TestHelpers.send(limiter, "alice", 3);       // t = 0 s
        clock.advance(Duration.ofSeconds(5));
        TestHelpers.send(limiter, "alice", 2);       // t = 5 s
        assertFalse(limiter.allowRequest("alice"));

        clock.advance(Duration.ofSeconds(5));        // t = 10 s: only the first 3 expire
        assertEquals(3, TestHelpers.countAccepted(limiter, "alice", 10));
    }

    @Test
    void noDoubleBurstAcrossWhatWouldBeAFixedWindowBoundary() {
        clock.advance(Duration.ofSeconds(9));
        TestHelpers.send(limiter, "alice", 5);       // t = 9 s

        clock.advance(Duration.ofSeconds(2));        // t = 11 s: a fixed window would reset here
        assertFalse(limiter.allowRequest("alice"), "sliding window still counts the last 10 s");
    }

    @Test
    void usersHaveSeparateLimits() {
        TestHelpers.send(limiter, "alice", 5);
        assertTrue(limiter.allowRequest("bob"));
    }

    @Test
    void rejectsBadArguments() {
        assertThrows(InvalidConfigException.class, () -> new SlidingWindowLimiter(-1, Duration.ofSeconds(1), clock));
        assertThrows(InvalidConfigException.class, () -> new SlidingWindowLimiter(1, Duration.ofSeconds(-1), clock));
    }
}
