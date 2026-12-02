package com.ratelimiter.simulation;

import com.ratelimiter.server.ApiRequest;
import com.ratelimiter.server.FakeApiServer;

import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One simulated client: sends requests for one user until the run ends or is stopped.
 *
 * <p>Timing: after each request the client sleeps for {@code 1000 / rate} ms, where the
 * rate comes from the load profile for the current point in the run. Time is read from
 * an injected {@link Clock} and sleeping goes through a {@link Sleeper}, so tests can
 * run this loop with fake time.
 */
public class ClientTask implements Runnable {

    private static final Logger LOG = Logger.getLogger(ClientTask.class.getName());

    public static final String ENDPOINT = "/api/data";

    private final String userId;
    private final FakeApiServer server;
    private final LoadProfile profile;
    private final double baseRate;
    private final long durationMillis;
    private final Clock clock;
    private final Sleeper sleeper;
    private final AtomicBoolean stopRequested;
    private final AtomicLong sent = new AtomicLong();

    public ClientTask(String userId, FakeApiServer server, LoadSettings settings,
                      Clock clock, Sleeper sleeper, AtomicBoolean stopRequested) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.server = Objects.requireNonNull(server, "server");
        this.profile = settings.profile();
        this.baseRate = settings.requestsPerSecond();
        this.durationMillis = settings.duration().toMillis();
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
        this.stopRequested = Objects.requireNonNull(stopRequested, "stopRequested");
    }

    @Override
    public void run() {
        long start = clock.millis();
        while (!stopRequested.get() && !Thread.currentThread().isInterrupted()) {
            long elapsed = clock.millis() - start;
            if (elapsed >= durationMillis) {
                break; // run finished
            }
            double rate = profile.requestsPerSecond(baseRate, (double) elapsed / durationMillis);
            try {
                server.handle(new ApiRequest(userId, ENDPOINT, clock.instant()));
                sent.incrementAndGet();
            } catch (RuntimeException e) {
                // One failed request should not kill the client thread.
                LOG.log(Level.SEVERE, "Request from " + userId + " failed", e);
            }
            try {
                sleeper.sleep(Math.max(1, Math.round(1000.0 / rate)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // keep the flag so the loop exits
                break;
            }
        }
    }

    public String getUserId() {
        return userId;
    }

    public long getRequestsSent() {
        return sent.get();
    }
}
