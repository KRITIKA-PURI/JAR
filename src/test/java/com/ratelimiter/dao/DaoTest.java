package com.ratelimiter.dao;

import com.ratelimiter.exception.PersistenceException;
import com.ratelimiter.model.RequestLogEntry;
import com.ratelimiter.model.RunSummary;
import com.ratelimiter.model.TimeBucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs against a real SQLite file in a temporary folder. */
class DaoTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @TempDir
    Path tempDir;

    private DatabaseManager db;
    private RunSummaryDao runDao;
    private RequestLogDao logDao;

    @BeforeEach
    void setUp() {
        db = new DatabaseManager("jdbc:sqlite:" + tempDir.resolve("test.db"));
        db.initSchema();
        runDao = new RunSummaryDao(db);
        logDao = new RequestLogDao(db);
    }

    private static RequestLogEntry entry(String user, long offsetMillis, int status) {
        return RequestLogEntry.pending(user, T0.plusMillis(offsetMillis), status);
    }

    @Test
    void insertAssignsIdAndFindByIdReturnsTheRun() {
        RunSummary saved = runDao.insert(RunSummary.started("Token Bucket", T0));

        assertTrue(saved.id() > 0);
        RunSummary loaded = runDao.findById(saved.id()).orElseThrow();
        assertEquals("Token Bucket", loaded.algorithm());
        assertEquals(T0, loaded.startedAt());
        assertNull(loaded.endedAt(), "a run in progress has no end time");
    }

    @Test
    void updateStoresEndTimeAndTotals() {
        RunSummary saved = runDao.insert(RunSummary.started("Fixed Window", T0));
        runDao.update(saved.finished(T0.plusSeconds(30), 70, 30));

        RunSummary loaded = runDao.findById(saved.id()).orElseThrow();
        assertEquals(T0.plusSeconds(30), loaded.endedAt());
        assertEquals(100, loaded.totalRequests());
        assertEquals(70, loaded.accepted());
        assertEquals(30, loaded.rejected());
        assertEquals(70.0, loaded.acceptanceRate());
    }

    @Test
    void updatingAMissingRunIsAnError() {
        RunSummary ghost = new RunSummary(999, "Leaky Bucket", T0, T0, 0, 0, 0);
        assertThrows(PersistenceException.class, () -> runDao.update(ghost));
    }

    @Test
    void findAllReturnsNewestFirst() {
        runDao.insert(RunSummary.started("Fixed Window", T0));
        runDao.insert(RunSummary.started("Sliding Window", T0.plusSeconds(60)));

        List<String> algorithms = runDao.findAll().stream().map(RunSummary::algorithm).toList();
        assertEquals(List.of("Sliding Window", "Fixed Window"), algorithms);
    }

    @Test
    void batchInsertAndSelectByRun() {
        long run1 = runDao.insert(RunSummary.started("Token Bucket", T0)).id();
        long run2 = runDao.insert(RunSummary.started("Leaky Bucket", T0)).id();

        assertEquals(3, logDao.insertBatch(run1, List.of(
                entry("user-1", 0, 200), entry("user-2", 10, 429), entry("user-1", 20, 200))));
        logDao.insert(run2, entry("user-9", 5, 200));

        List<RequestLogEntry> rows = logDao.findByRun(run1);
        assertEquals(3, rows.size());
        assertEquals(List.of(200, 429, 200), rows.stream().map(RequestLogEntry::statusCode).toList());
        assertTrue(rows.stream().allMatch(r -> r.runId() == run1 && r.id() > 0));
        assertEquals(1, logDao.countByRun(run2));
    }

    @Test
    void largeBatchIsSavedInOneGo() {
        long runId = runDao.insert(RunSummary.started("Token Bucket", T0)).id();
        List<RequestLogEntry> rows = new ArrayList<>();
        for (int i = 0; i < 5_000; i++) {
            rows.add(entry("user-" + (i % 7), i, i % 3 == 0 ? 429 : 200));
        }
        assertEquals(5_000, logDao.insertBatch(runId, rows));
        assertEquals(5_000, logDao.countByRun(runId));
    }

    @Test
    void failedBatchIsRolledBackCompletely() {
        long runId = runDao.insert(RunSummary.started("Token Bucket", T0)).id();
        List<RequestLogEntry> rows = List.of(
                entry("user-1", 0, 200),
                entry("user-1", 1, 200),
                entry(null, 2, 200)); // user_id is NOT NULL: the third row fails

        assertThrows(PersistenceException.class, () -> logDao.insertBatch(runId, rows));
        assertEquals(0, logDao.countByRun(runId), "the two good rows must be rolled back too");
    }

    @Test
    void foreignKeyRejectsRowsForAMissingRun() {
        assertThrows(PersistenceException.class, () -> logDao.insert(12345, entry("user-1", 0, 200)));
    }

    @Test
    void deletingARunCascadesToItsRequestLog() {
        long runId = runDao.insert(RunSummary.started("Sliding Window", T0)).id();
        logDao.insertBatch(runId, List.of(entry("user-1", 0, 200), entry("user-1", 1, 429)));

        assertTrue(runDao.delete(runId));

        assertTrue(runDao.findById(runId).isEmpty());
        assertEquals(0, logDao.countByRun(runId));
        assertFalse(runDao.delete(runId), "deleting twice finds nothing");
    }

    @Test
    void deleteByRunRemovesOnlyThatRunsRows() {
        long run1 = runDao.insert(RunSummary.started("A", T0)).id();
        long run2 = runDao.insert(RunSummary.started("B", T0)).id();
        logDao.insertBatch(run1, List.of(entry("u", 0, 200), entry("u", 1, 200)));
        logDao.insertBatch(run2, List.of(entry("u", 0, 200)));

        assertEquals(2, logDao.deleteByRun(run1));
        assertEquals(1, logDao.countByRun(run2));
    }

    @Test
    void countsPerSecondGroupsRowsFromTheRunStart() {
        long runId = runDao.insert(RunSummary.started("Fixed Window", T0)).id();
        logDao.insertBatch(runId, List.of(
                entry("u", 100, 200), entry("u", 900, 429),     // second 0
                entry("u", 1_200, 200), entry("u", 1_999, 200),  // second 1
                entry("u", 3_050, 429)));                        // second 3

        assertEquals(List.of(new TimeBucket(0, 1, 1), new TimeBucket(1, 2, 0), new TimeBucket(3, 0, 1)),
                logDao.countsPerSecond(runId, T0));
    }

    @Test
    void unreachableDatabaseThrowsPersistenceException() {
        DatabaseManager broken = new DatabaseManager("jdbc:sqlite:" + tempDir.resolve("missing/dir/x.db"));
        PersistenceException e = assertThrows(PersistenceException.class, broken::initSchema);
        assertTrue(e.getMessage().contains("missing"), e.getMessage());
    }
}
