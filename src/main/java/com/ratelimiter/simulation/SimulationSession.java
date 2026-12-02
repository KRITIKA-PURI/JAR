package com.ratelimiter.simulation;

import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.core.RateLimiterFactory;
import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.dao.DatabaseManager;
import com.ratelimiter.dao.RequestLogDao;
import com.ratelimiter.dao.RunSummaryDao;
import com.ratelimiter.exception.PersistenceException;
import com.ratelimiter.metrics.MetricsCollector;
import com.ratelimiter.metrics.MetricsSnapshot;
import com.ratelimiter.model.RequestLogEntry;
import com.ratelimiter.model.RunSummary;
import com.ratelimiter.server.FakeApiServer;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One complete simulation: rate limiter + fake server + load generator + metrics + database.
 * Both the dashboard and the demo runner use this class.
 *
 * <p>Persistence runs on its own background thread: every 500 ms it takes the buffered
 * responses from the {@link MetricsCollector} and writes them as one transactional batch.
 * Client threads never wait for the database.
 *
 * <p>If the database is unavailable, the error is logged and counted, persistence is
 * switched off or the batch is dropped, and the simulation carries on (as the spec requires).
 *
 * <p>Each algorithm used is stored as its own row in {@code simulation_run}. Switching
 * algorithm mid-session closes the current run and opens a new one.
 */
public class SimulationSession {

    private static final Logger LOG = Logger.getLogger(SimulationSession.class.getName());

    private static final long FLUSH_INTERVAL_MILLIS = 500;
    private static final int BATCH_SIZE = 2_000;

    private final RateLimiterSettings limiterSettings;
    private final LoadSettings loadSettings;
    private final Clock clock;
    private final MetricsCollector metrics = new MetricsCollector();
    private final List<RunSummary> completedRuns = new ArrayList<>();
    private final AtomicLong persistenceErrors = new AtomicLong();
    private final AtomicLong droppedLogRows = new AtomicLong();

    /** Guards the current run against a switch and a flush happening at the same time. */
    private final Object runLock = new Object();

    private AlgorithmType algorithm;
    private RunSummaryDao runDao;     // null when persistence is off
    private RequestLogDao logDao;     // null when persistence is off
    private RunSummary currentRun;    // guarded by runLock
    private volatile String lastPersistenceError;

    private FakeApiServer server;
    private LoadGenerator generator;
    private ScheduledExecutorService flusher;
    private boolean started;
    private boolean finished;

    /**
     * @param db database to save runs to, or null to run without persistence
     */
    public SimulationSession(AlgorithmType algorithm, RateLimiterSettings limiterSettings,
                             LoadSettings loadSettings, DatabaseManager db) {
        this(algorithm, limiterSettings, loadSettings, db, Clock.systemUTC());
    }

    SimulationSession(AlgorithmType algorithm, RateLimiterSettings limiterSettings,
                      LoadSettings loadSettings, DatabaseManager db, Clock clock) {
        this.algorithm = Objects.requireNonNull(algorithm, "algorithm");
        this.limiterSettings = Objects.requireNonNull(limiterSettings, "limiterSettings");
        this.loadSettings = Objects.requireNonNull(loadSettings, "loadSettings");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (db != null) {
            this.runDao = new RunSummaryDao(db);
            this.logDao = new RequestLogDao(db);
            try {
                db.initSchema();
            } catch (PersistenceException e) {
                disablePersistence(e);
            }
        }
    }

    /** Starts the load. A session can only be started once. */
    public synchronized void start() {
        if (started) {
            throw new IllegalStateException("Session already started");
        }
        started = true;
        server = new FakeApiServer(RateLimiterFactory.create(algorithm, limiterSettings, clock), clock);
        server.addListener(metrics);
        metrics.setRecordRequests(isPersistenceEnabled());
        synchronized (runLock) {
            openRun();
        }

        flusher = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "db-writer");
            thread.setDaemon(true);
            return thread;
        });
        flusher.scheduleWithFixedDelay(this::flushSafely, FLUSH_INTERVAL_MILLIS, FLUSH_INTERVAL_MILLIS,
                TimeUnit.MILLISECONDS);

        generator = new LoadGenerator(server, loadSettings, clock, Sleeper.REAL);
        generator.start();
        LOG.info(() -> "Simulation started with " + algorithm.getDisplayName()
                + (isPersistenceEnabled() ? "" : " (persistence off)"));
    }

    /**
     * Swaps to another algorithm while running. The new limiter starts with fresh state,
     * the current run is saved and a new run row is started for the new algorithm.
     */
    public synchronized void switchAlgorithm(AlgorithmType newAlgorithm) {
        Objects.requireNonNull(newAlgorithm, "newAlgorithm");
        if (!started || finished || newAlgorithm == algorithm) {
            algorithm = newAlgorithm;
            return;
        }
        synchronized (runLock) {
            // A request already inside the server at this instant may be counted in the
            // next run; at a few hundred requests per second that is at most a handful.
            flush();
            closeRun();
            metrics.reset();
            algorithm = newAlgorithm;
            server.switchLimiter(RateLimiterFactory.create(newAlgorithm, limiterSettings, clock));
            openRun();
        }
    }

    /** Stops the clients (if still running), writes the last rows and closes the run. Safe to call twice. */
    public synchronized void stop() {
        if (!started || finished) {
            return;
        }
        generator.stop();
        finish();
    }

    /**
     * Waits for the run to end on its own (its duration has passed), then finishes it.
     *
     * @return true if the run ended within the timeout
     */
    public boolean awaitCompletion(Duration timeout) throws InterruptedException {
        LoadGenerator current;
        synchronized (this) {
            current = generator;
        }
        boolean done = current == null || current.awaitCompletion(timeout);
        if (done) {
            stop();
        }
        return done;
    }

    /** True while client threads are still sending requests. */
    public synchronized boolean isRunning() {
        return started && !finished && generator.isRunning();
    }

    public MetricsCollector getMetrics() {
        return metrics;
    }

    public synchronized AlgorithmType getAlgorithm() {
        return algorithm;
    }

    public LoadSettings getLoadSettings() {
        return loadSettings;
    }

    public RateLimiterSettings getLimiterSettings() {
        return limiterSettings;
    }

    /** Runs finished so far in this session (one per algorithm used), oldest first. */
    public List<RunSummary> getCompletedRuns() {
        synchronized (runLock) {
            return List.copyOf(completedRuns);
        }
    }

    public boolean isPersistenceEnabled() {
        return runDao != null;
    }

    public long getPersistenceErrorCount() {
        return persistenceErrors.get();
    }

    /** Message of the most recent database error, or null if there has been none. */
    public String getLastPersistenceError() {
        return lastPersistenceError;
    }

    public long getDroppedLogRows() {
        return droppedLogRows.get();
    }

    // ------------------------------------------------------------------ internals

    private void finish() {
        flusher.shutdown();
        try {
            flusher.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (runLock) {
            flush();
            closeRun();
        }
        finished = true;
        LOG.info(() -> "Simulation stopped. Requests sent: " + generator.getRequestsSent()
                + ", persistence errors: " + persistenceErrors.get());
    }

    /** Called by the background thread; an exception here would silently cancel future flushes. */
    private void flushSafely() {
        try {
            synchronized (runLock) {
                flush();
            }
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Unexpected error while saving request log", e);
        }
    }

    /** Writes all buffered responses for the current run. Caller holds runLock. */
    private void flush() {
        while (true) {
            List<RequestLogEntry> batch = metrics.drainPendingLog(BATCH_SIZE);
            if (batch.isEmpty()) {
                return;
            }
            if (logDao == null || currentRun == null) {
                droppedLogRows.addAndGet(batch.size()); // nowhere to save them
                continue;
            }
            try {
                logDao.insertBatch(currentRun.id(), batch);
            } catch (PersistenceException e) {
                droppedLogRows.addAndGet(batch.size());
                recordPersistenceError(e);
            }
        }
    }

    /** Starts a new run record for the current algorithm. Caller holds runLock. */
    private void openRun() {
        RunSummary run = RunSummary.started(algorithm.getDisplayName(), clock.instant());
        if (runDao != null) {
            try {
                run = runDao.insert(run);
            } catch (PersistenceException e) {
                recordPersistenceError(e);
            }
        }
        currentRun = run;
    }

    /** Stores the current run's end time and totals. Caller holds runLock. */
    private void closeRun() {
        if (currentRun == null) {
            return;
        }
        MetricsSnapshot snapshot = metrics.snapshot();
        RunSummary done = currentRun.finished(clock.instant(), snapshot.accepted(), snapshot.rejected());
        completedRuns.add(done);
        if (runDao != null && done.id() > 0) {
            try {
                runDao.update(done);
            } catch (PersistenceException e) {
                recordPersistenceError(e);
            }
        }
        LOG.info(() -> String.format("Run finished: %s - %d requests, %d accepted, %d rejected (%.1f%% accepted)",
                done.algorithm(), done.totalRequests(), done.accepted(), done.rejected(), done.acceptanceRate()));
        currentRun = null;
    }

    private void disablePersistence(PersistenceException cause) {
        runDao = null;
        logDao = null;
        recordPersistenceError(cause);
        LOG.warning("Database unavailable; the simulation will run without saving results");
    }

    private void recordPersistenceError(PersistenceException e) {
        persistenceErrors.incrementAndGet();
        lastPersistenceError = e.getMessage();
        LOG.log(Level.SEVERE, "Persistence failure: " + e.getMessage());
    }
}
