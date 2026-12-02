package com.ratelimiter.simulation;

import com.ratelimiter.core.FixedWindowLimiter;
import com.ratelimiter.metrics.MetricsCollector;
import com.ratelimiter.metrics.MetricsSnapshot;
import com.ratelimiter.server.FakeApiServer;
import com.ratelimiter.testutil.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs a client on the test thread with a fake clock: "sleeping" just moves the
 * clock forward, so the request counts are exact and the test is instant.
 */
class ClientTaskTest {

    private MutableClock clock;
    private FakeApiServer server;
    private MetricsCollector metrics;
    private final Sleeper fakeSleep = millis -> clock.advanceMillis(millis);

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        server = new FakeApiServer(new FixedWindowLimiter(5, Duration.ofSeconds(1), clock), clock);
        metrics = new MetricsCollector();
        server.addListener(metrics);
    }

    @Test
    void steadyProfileSendsRateTimesDurationRequests() {
        LoadSettings settings = new LoadSettings(1, 10, LoadProfile.STEADY, Duration.ofSeconds(2));
        ClientTask task = new ClientTask("user-1", server, settings, clock, fakeSleep, new AtomicBoolean());

        task.run();

        // 10 req/s for 2 s = one request every 100 ms at t = 0, 100, ..., 1900.
        assertEquals(20, task.getRequestsSent());
        MetricsSnapshot snapshot = metrics.snapshot();
        assertEquals(20, snapshot.total());
        // The limit is 5 per 1 s window and 10 arrive per window: 5 accepted, 5 rejected, twice.
        assertEquals(10, snapshot.accepted());
        assertEquals(10, snapshot.rejected());
    }

    @Test
    void lowerLoadMeansNoRejections() {
        LoadSettings settings = new LoadSettings(1, 4, LoadProfile.STEADY, Duration.ofSeconds(3));
        ClientTask task = new ClientTask("user-1", server, settings, clock, fakeSleep, new AtomicBoolean());

        task.run();

        assertEquals(12, task.getRequestsSent());
        assertEquals(0, metrics.snapshot().rejected());
    }

    @Test
    void rampUpSendsMoreRequestsLaterInTheRun() {
        LoadSettings settings = new LoadSettings(1, 10, LoadProfile.RAMP_UP, Duration.ofSeconds(10));
        MetricsCollector firstHalf = new MetricsCollector();
        server.addListener((req, resp) -> {
            if (clock.millis() - MutableClock.DEFAULT_START.toEpochMilli() < 5_000) {
                firstHalf.onResponse(req, resp);
            }
        });

        new ClientTask("user-1", server, settings, clock, fakeSleep, new AtomicBoolean()).run();

        long early = firstHalf.snapshot().total();
        long late = metrics.snapshot().total() - early;
        assertTrue(late > early * 2, "expected ramp-up: early=" + early + ", late=" + late);
    }

    @Test
    void stopFlagEndsTheLoopImmediately() {
        LoadSettings settings = new LoadSettings(1, 10, LoadProfile.STEADY, Duration.ofSeconds(60));
        AtomicBoolean stop = new AtomicBoolean(true);
        ClientTask task = new ClientTask("user-1", server, settings, clock, fakeSleep, stop);

        task.run();

        assertEquals(0, task.getRequestsSent());
    }
}
