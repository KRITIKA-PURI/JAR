package com.ratelimiter.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Small helpers shared by the algorithm tests. */
final class TestHelpers {

    private TestHelpers() {
    }

    /** Sends {@code n} requests and asserts every one is accepted. */
    static void send(RateLimiter limiter, String userId, int n) {
        for (int i = 0; i < n; i++) {
            assertTrue(limiter.allowRequest(userId), "setup request " + (i + 1) + " should be accepted");
        }
    }

    /** Sends {@code n} requests and returns how many were accepted. */
    static int countAccepted(RateLimiter limiter, String userId, int n) {
        int accepted = 0;
        for (int i = 0; i < n; i++) {
            if (limiter.allowRequest(userId)) {
                accepted++;
            }
        }
        return accepted;
    }
}
