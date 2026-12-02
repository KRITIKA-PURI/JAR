package com.ratelimiter.server;

import com.ratelimiter.core.FixedWindowLimiter;
import com.ratelimiter.core.SlidingWindowLimiter;
import com.ratelimiter.testutil.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FakeApiServerTest {

    private MutableClock clock;
    private FakeApiServer server;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        server = new FakeApiServer(new FixedWindowLimiter(3, Duration.ofSeconds(1), clock), clock);
    }

    private ApiResponse call(String userId) {
        return server.handle(new ApiRequest(userId, "/api/data", clock.instant()));
    }

    @Test
    void returns200WithinLimitAnd429AfterIt() {
        for (int i = 0; i < 3; i++) {
            ApiResponse response = call("alice");
            assertEquals(ApiResponse.OK, response.statusCode());
            assertTrue(response.isAccepted());
        }
        ApiResponse rejected = call("alice");
        assertEquals(ApiResponse.TOO_MANY_REQUESTS, rejected.statusCode());
        assertEquals("Too Many Requests", rejected.message());
        assertFalse(rejected.isAccepted());
    }

    @Test
    void onlyAcceptedRequestsReachTheServer() {
        for (int i = 0; i < 5; i++) {
            call("alice");
        }
        assertEquals(3, server.getProcessedCount());
    }

    @Test
    void blockedUserRecoversWhenTheWindowPasses() {
        for (int i = 0; i < 4; i++) {
            call("alice");
        }
        assertFalse(call("alice").isAccepted());
        clock.advance(Duration.ofSeconds(1));
        assertTrue(call("alice").isAccepted());
    }

    @Test
    void switchingLimiterStartsWithFreshState() {
        for (int i = 0; i < 4; i++) {
            call("alice");
        }
        assertFalse(call("alice").isAccepted());

        SlidingWindowLimiter sliding = new SlidingWindowLimiter(3, Duration.ofSeconds(1), clock);
        server.switchLimiter(sliding);

        assertSame(sliding, server.getLimiter());
        assertTrue(call("alice").isAccepted(), "new algorithm has no memory of earlier requests");
    }

    @Test
    void listenersSeeEveryResponseAndABrokenListenerIsIsolated() {
        List<Integer> codes = new ArrayList<>();
        server.addListener((request, response) -> {
            throw new IllegalStateException("broken listener");
        });
        server.addListener((request, response) -> codes.add(response.statusCode()));

        for (int i = 0; i < 4; i++) {
            call("alice");
        }
        assertEquals(List.of(200, 200, 200, 429), codes);
    }
}
