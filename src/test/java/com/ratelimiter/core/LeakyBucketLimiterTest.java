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

class LeakyBucketLimiterTest {

    private MutableClock clock;
    private LeakyBucketLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        limiter = new LeakyBucketLimiter(5, 1.0, clock); // queue of 5, processes 1 per second
    }

    @Test
    void acceptsRequestsWhileQueueHasRoom() {
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allowRequest("alice"));
        }
        assertEquals(5, limiter.getQueueSize("alice"));
    }

    @Test
    void rejectsWhenQueueIsFull() {
        TestHelpers.send(limiter, "alice", 5);
        assertFalse(limiter.allowRequest("alice"));
        assertEquals(5, limiter.getQueueSize("alice"), "rejected requests do not join the queue");
    }

    @Test
    void recoversAsTheQueueDrainsAtConstantRate() {
        TestHelpers.send(limiter, "alice", 5);

        clock.advance(Duration.ofMillis(999));
        assertFalse(limiter.allowRequest("alice"), "nothing has finished processing yet");

        clock.advanceMillis(1);                       // 1 s: one request processed
        assertTrue(limiter.allowRequest("alice"));
        assertFalse(limiter.allowRequest("alice"));

        clock.advance(Duration.ofSeconds(3));         // 3 more processed
        assertEquals(3, TestHelpers.countAccepted(limiter, "alice", 10));
    }

    @Test
    void leftoverTimeCarriesOverBetweenLeaks() {
        TestHelpers.send(limiter, "alice", 5);
        clock.advance(Duration.ofMillis(1_500));      // 1.5 requests' worth of time
        assertEquals(4, limiter.getQueueSize("alice"));
        clock.advance(Duration.ofMillis(500));        // the leftover 0.5 + 0.5 = one more
        assertEquals(3, limiter.getQueueSize("alice"));
    }

    @Test
    void emptyQueueDoesNotStoreUpCredit() {
        assertTrue(limiter.allowRequest("alice"));
        clock.advance(Duration.ofMinutes(10));         // queue drains to empty and stays empty
        assertEquals(0, limiter.getQueueSize("alice"));
        // An idle bucket gives no extra allowance: still only `capacity` fit.
        assertEquals(5, TestHelpers.countAccepted(limiter, "alice", 20));
    }

    @Test
    void unknownUserHasEmptyQueue() {
        assertEquals(0, limiter.getQueueSize("nobody"));
    }

    @Test
    void rejectsBadArguments() {
        assertThrows(InvalidConfigException.class, () -> new LeakyBucketLimiter(0, 1.0, clock));
        assertThrows(InvalidConfigException.class, () -> new LeakyBucketLimiter(5, -2.0, clock));
    }
}
