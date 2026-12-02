package com.ratelimiter.simulation;

import com.ratelimiter.core.TokenBucketLimiter;
import com.ratelimiter.metrics.MetricsCollector;
import com.ratelimiter.metrics.MetricsSnapshot;
import com.ratelimiter.metrics.UserStats;
import com.ratelimiter.server.FakeApiServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Uses real threads and real time, so it checks behaviour loosely and keeps runs short. */
class LoadGeneratorTest {

    private final MetricsCollector metrics = new MetricsCollector();

    private FakeApiServer newServer() {
        FakeApiServer server = new FakeApiServer(new TokenBucketLimiter(5, 5.0, Clock.systemUTC()));
        server.addListener(metrics);
        return server;
    }

    @Test
    @Timeout(10)
    void allClientsRunConcurrentlyAndFinishOnTheirOwn() throws Exception {
        LoadGenerator generator = new LoadGenerator(newServer(),
                new LoadSettings(4, 50, LoadProfile.STEADY, Duration.ofMillis(600)));

        generator.start();
        assertTrue(generator.awaitCompletion(Duration.ofSeconds(5)));
        assertFalse(generator.isRunning());

        MetricsSnapshot snapshot = metrics.snapshot();
        List<String> users = snapshot.users().stream().map(UserStats::userId).toList();
        assertEquals(List.of("user-1", "user-2", "user-3", "user-4"), users);
        assertEquals(generator.getRequestsSent(), snapshot.total());
        assertTrue(snapshot.rejected() > 0, "50 req/s against a 5 req/s bucket must be rejected sometimes");
        assertTrue(snapshot.accepted() >= 4 * 5, "each user gets at least its initial burst of 5");
    }

    @Test
    @Timeout(10)
    void stopEndsALongRunQuickly() {
        LoadGenerator generator = new LoadGenerator(newServer(),
                new LoadSettings(3, 20, LoadProfile.STEADY, Duration.ofMinutes(10)));
        generator.start();
        assertTrue(generator.isRunning());

        long before = System.nanoTime();
        generator.stop();
        long tookMillis = (System.nanoTime() - before) / 1_000_000;

        assertFalse(generator.isRunning());
        assertTrue(tookMillis < 2_000, "stop took " + tookMillis + " ms");
    }

    @Test
    void cannotStartTwice() {
        LoadGenerator generator = new LoadGenerator(newServer(),
                new LoadSettings(1, 1, LoadProfile.STEADY, Duration.ofMillis(100)));
        generator.start();
        try {
            assertThrows(IllegalStateException.class, generator::start);
        } finally {
            generator.stop();
        }
    }
}
