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

class FixedWindowLimiterTest {

    private MutableClock clock;
    private FixedWindowLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        limiter = new FixedWindowLimiter(5, Duration.ofSeconds(10), clock);
    }

    @Test
    void acceptsRequestsWithinLimit() {
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allowRequest("alice"), "request " + (i + 1) + " should be accepted");
        }
    }

    @Test
    void rejectsRequestsOverLimit() {
        TestHelpers.send(limiter, "alice", 5);
        assertFalse(limiter.allowRequest("alice"));
        assertFalse(limiter.allowRequest("alice"));
    }

    @Test
    void recoversWhenNextWindowStarts() {
        TestHelpers.send(limiter, "alice", 5);
        assertFalse(limiter.allowRequest("alice"));

        clock.advance(Duration.ofMillis(9_999)); // still the same window
        assertFalse(limiter.allowRequest("alice"));

        clock.advanceMillis(1); // exactly at the next boundary
        assertEquals(5, TestHelpers.countAccepted(limiter, "alice", 10));
    }

    @Test
    void windowsAreAlignedToBoundariesNotFirstRequest() {
        clock.advance(Duration.ofSeconds(8)); // first request late in the window
        TestHelpers.send(limiter, "alice", 5);
        assertFalse(limiter.allowRequest("alice"));

        clock.advance(Duration.ofSeconds(2)); // only 2 s later, but a new window
        assertTrue(limiter.allowRequest("alice"));
    }

    @Test
    void usersHaveSeparateLimits() {
        TestHelpers.send(limiter, "alice", 5);
        assertFalse(limiter.allowRequest("alice"));
        assertTrue(limiter.allowRequest("bob"));
    }

    @Test
    void resetClearsAllState() {
        TestHelpers.send(limiter, "alice", 5);
        limiter.reset();
        assertTrue(limiter.allowRequest("alice"));
    }

    @Test
    void rejectsBadArguments() {
        assertThrows(InvalidConfigException.class, () -> new FixedWindowLimiter(0, Duration.ofSeconds(1), clock));
        assertThrows(InvalidConfigException.class, () -> new FixedWindowLimiter(5, Duration.ZERO, clock));
        assertThrows(IllegalArgumentException.class, () -> limiter.allowRequest(null));
        assertThrows(IllegalArgumentException.class, () -> limiter.allowRequest("  "));
    }
}
