package com.ratelimiter.simulation;

import com.ratelimiter.server.FakeApiServer;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * Runs one {@link ClientTask} per client on a thread pool, all sending requests at the same time.
 *
 * <p>Threads are daemon threads, so a forgotten generator never stops the JVM from exiting.
 * {@code start}/{@code stop} are synchronized so the dashboard's buttons cannot race each other.
 */
public class LoadGenerator {

    private static final Logger LOG = Logger.getLogger(LoadGenerator.class.getName());

    private final FakeApiServer server;
    private final LoadSettings settings;
    private final Clock clock;
    private final Sleeper sleeper;
    private final AtomicBoolean stopRequested = new AtomicBoolean();
    private final List<ClientTask> tasks = new ArrayList<>();
    private ExecutorService executor;

    public LoadGenerator(FakeApiServer server, LoadSettings settings) {
        this(server, settings, Clock.systemUTC(), Sleeper.REAL);
    }

    public LoadGenerator(FakeApiServer server, LoadSettings settings, Clock clock, Sleeper sleeper) {
        this.server = Objects.requireNonNull(server, "server");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    /** Starts all clients. A generator can only be started once. */
    public synchronized void start() {
        if (executor != null) {
            throw new IllegalStateException("LoadGenerator has already been started");
        }
        executor = Executors.newFixedThreadPool(settings.clientCount(), daemonThreads());
        for (int i = 1; i <= settings.clientCount(); i++) {
            ClientTask task = new ClientTask("user-" + i, server, settings, clock, sleeper, stopRequested);
            tasks.add(task);
            executor.submit(task);
        }
        executor.shutdown(); // accept no new tasks; the submitted ones keep running
        LOG.info(() -> "Load started: " + settings.clientCount() + " clients, "
                + settings.requestsPerSecond() + " req/s each, profile " + settings.profile().getKey()
                + ", duration " + settings.duration().toSeconds() + " s");
    }

    /** Asks every client to stop and waits briefly for the threads to finish. */
    public synchronized void stop() {
        if (executor == null) {
            return;
        }
        stopRequested.set(true);
        executor.shutdownNow(); // interrupts clients that are sleeping
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                LOG.warning("Some client threads did not stop within 5 seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Waits until all clients finish on their own (the run's duration has passed). */
    public boolean awaitCompletion(Duration timeout) throws InterruptedException {
        ExecutorService current;
        synchronized (this) {
            current = executor;
        }
        return current == null || current.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** True from {@link #start()} until every client thread has finished. */
    public synchronized boolean isRunning() {
        return executor != null && !executor.isTerminated();
    }

    public synchronized long getRequestsSent() {
        return tasks.stream().mapToLong(ClientTask::getRequestsSent).sum();
    }

    public LoadSettings getSettings() {
        return settings;
    }

    private static ThreadFactory daemonThreads() {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, "client-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
