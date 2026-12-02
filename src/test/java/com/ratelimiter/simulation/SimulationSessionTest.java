package com.ratelimiter.simulation;

import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.dao.DatabaseManager;
import com.ratelimiter.dao.RequestLogDao;
import com.ratelimiter.dao.RunSummaryDao;
import com.ratelimiter.model.RunSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** End-to-end: real threads, real time (kept short), real SQLite file. */
class SimulationSessionTest {

    private static final RateLimiterSettings LIMITS = new RateLimiterSettings(5, 1, 5, 5.0, 5, 5.0);

    @TempDir
    Path tempDir;

    private DatabaseManager newDb() {
        return new DatabaseManager("jdbc:sqlite:" + tempDir.resolve("sim.db"));
    }

    @Test
    @Timeout(20)
    void everyResponseIsSavedAndTheRunTotalsMatch() throws Exception {
        DatabaseManager db = newDb();
        SimulationSession session = new SimulationSession(AlgorithmType.SLIDING, LIMITS,
                new LoadSettings(3, 30, LoadProfile.STEADY, Duration.ofMillis(1_500)), db);

        session.start();
        assertTrue(session.awaitCompletion(Duration.ofSeconds(10)));
        assertFalse(session.isRunning());

        List<RunSummary> runs = new RunSummaryDao(db).findAll();
        assertEquals(1, runs.size());
        RunSummary run = runs.get(0);
        assertEquals("Sliding Window", run.algorithm());
        assertTrue(run.endedAt() != null && run.totalRequests() > 0);
        assertTrue(run.rejected() > 0, "30 req/s against 5 per second must be rejected sometimes");
        assertEquals(run.totalRequests(), new RequestLogDao(db).countByRun(run.id()),
                "every request outcome is stored");
        assertEquals(run.totalRequests(), session.getMetrics().snapshot().total());
        assertEquals(0, session.getPersistenceErrorCount());
    }

    @Test
    @Timeout(20)
    void switchingAlgorithmClosesTheRunAndStartsANewOne() throws Exception {
        DatabaseManager db = newDb();
        SimulationSession session = new SimulationSession(AlgorithmType.FIXED, LIMITS,
                new LoadSettings(2, 20, LoadProfile.STEADY, Duration.ofSeconds(30)), db);

        session.start();
        Thread.sleep(600);
        session.switchAlgorithm(AlgorithmType.LEAKY);
        assertEquals(AlgorithmType.LEAKY, session.getAlgorithm());
        Thread.sleep(600);
        session.stop();

        List<RunSummary> completed = session.getCompletedRuns();
        assertEquals(List.of("Fixed Window", "Leaky Bucket"), completed.stream().map(RunSummary::algorithm).toList());
        assertTrue(completed.stream().allMatch(r -> r.totalRequests() > 0));
        assertEquals(2, new RunSummaryDao(db).findAll().size());
    }

    @Test
    @Timeout(20)
    void unavailableDatabaseIsReportedButTheSimulationStillRuns() throws Exception {
        DatabaseManager broken = new DatabaseManager("jdbc:sqlite:" + tempDir.resolve("no/such/dir/sim.db"));
        SimulationSession session = new SimulationSession(AlgorithmType.TOKEN, LIMITS,
                new LoadSettings(2, 20, LoadProfile.STEADY, Duration.ofMillis(800)), broken);

        assertFalse(session.isPersistenceEnabled());
        session.start();
        assertTrue(session.awaitCompletion(Duration.ofSeconds(10)));

        assertTrue(session.getPersistenceErrorCount() >= 1);
        assertTrue(session.getLastPersistenceError().contains("no/such/dir")
                || session.getLastPersistenceError().contains("no\\such\\dir"), session.getLastPersistenceError());
        assertTrue(session.getMetrics().snapshot().total() > 0, "requests were still handled");
        assertEquals(1, session.getCompletedRuns().size(), "the run summary is still kept in memory");
    }

    @Test
    @Timeout(20)
    void runsWithoutADatabase() throws Exception {
        SimulationSession session = new SimulationSession(AlgorithmType.TOKEN, LIMITS,
                new LoadSettings(1, 10, LoadProfile.STEADY, Duration.ofMillis(300)), null);
        session.start();
        assertTrue(session.awaitCompletion(Duration.ofSeconds(5)));
        session.stop(); // second stop is harmless
        assertEquals(0, session.getPersistenceErrorCount());
        assertEquals(1, session.getCompletedRuns().size());
    }
}
