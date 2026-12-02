package com.ratelimiter.metrics;

import com.ratelimiter.server.ApiRequest;
import com.ratelimiter.server.ApiResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetricsCollectorTest {

    private final MetricsCollector metrics = new MetricsCollector();
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private void record(String userId, boolean accepted) {
        ApiRequest request = new ApiRequest(userId, "/api/data", NOW);
        ApiResponse response = accepted ? ApiResponse.ok(userId, NOW) : ApiResponse.tooManyRequests(userId, NOW);
        metrics.onResponse(request, response);
    }

    @Test
    void countsTotalsAndPerUser() {
        record("user-1", true);
        record("user-1", false);
        record("user-2", true);

        MetricsSnapshot snapshot = metrics.snapshot();
        assertEquals(3, snapshot.total());
        assertEquals(2, snapshot.accepted());
        assertEquals(1, snapshot.rejected());
        assertEquals(66.666, snapshot.acceptanceRate(), 0.01);
        assertEquals(List.of(new UserStats("user-1", 1, 1), new UserStats("user-2", 1, 0)), snapshot.users());
    }

    @Test
    void takeIntervalReturnsCountsSinceLastCallThenResets() {
        record("user-1", true);
        record("user-1", false);
        assertEquals(new IntervalCounts(1, 1), metrics.takeInterval());
        assertEquals(new IntervalCounts(0, 0), metrics.takeInterval());
        record("user-1", true);
        assertEquals(new IntervalCounts(1, 0), metrics.takeInterval());
        assertEquals(3, metrics.snapshot().total(), "intervals do not affect running totals");
    }

    @Test
    void resetClearsTotals() {
        record("user-1", true);
        metrics.reset();
        assertEquals(0, metrics.snapshot().total());
        assertEquals(0, metrics.snapshot().users().size());
    }

    @Test
    void emptySnapshotHasFullAcceptanceRate() {
        assertEquals(100.0, metrics.snapshot().acceptanceRate());
    }

    @Test
    @Timeout(20)
    void noCountsAreLostUnderConcurrentUpdates() throws Exception {
        int threads = 16;
        int perThread = 5_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            String user = "user-" + (t % 4);
            futures.add(pool.submit(() -> {
                start.await();
                for (int i = 0; i < perThread; i++) {
                    record(user, i % 2 == 0);
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        MetricsSnapshot snapshot = metrics.snapshot();
        assertEquals((long) threads * perThread, snapshot.total());
        assertEquals((long) threads * perThread / 2, snapshot.accepted());
        assertEquals(4, snapshot.users().size());
        snapshot.users().forEach(u -> assertEquals(4L * perThread, u.total()));
    }
}
