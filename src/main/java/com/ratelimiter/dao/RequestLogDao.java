package com.ratelimiter.dao;

import com.ratelimiter.exception.PersistenceException;
import com.ratelimiter.model.RequestLogEntry;
import com.ratelimiter.model.TimeBucket;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * CRUD for the {@code request_log} table.
 *
 * <p>The simulation produces hundreds of rows per second, so they are written in
 * batches inside one transaction: one commit for the whole batch is far faster than
 * one per row, and if any row fails the whole batch is rolled back, so a run never
 * ends up with half a batch saved.
 */
public class RequestLogDao {

    private static final String INSERT =
            "INSERT INTO request_log (run_id, user_id, timestamp, status_code) VALUES (?, ?, ?, ?)";
    private static final String SELECT_BY_RUN = """
            SELECT id, run_id, user_id, timestamp, status_code
              FROM request_log WHERE run_id = ? ORDER BY timestamp, id""";
    private static final String COUNT_BY_RUN = "SELECT COUNT(*) FROM request_log WHERE run_id = ?";
    private static final String DELETE_BY_RUN = "DELETE FROM request_log WHERE run_id = ?";
    // Integer division groups rows into whole seconds since the run started.
    private static final String COUNTS_PER_SECOND = """
            SELECT (timestamp - ?) / 1000 AS second,
                   SUM(CASE WHEN status_code = 200 THEN 1 ELSE 0 END) AS accepted,
                   SUM(CASE WHEN status_code = 429 THEN 1 ELSE 0 END) AS rejected
              FROM request_log
             WHERE run_id = ?
             GROUP BY second
             ORDER BY second""";

    private final DatabaseManager db;

    public RequestLogDao(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** Saves one entry for a run. */
    public void insert(long runId, RequestLogEntry entry) {
        insertBatch(runId, List.of(entry));
    }

    /**
     * Saves all entries for a run in one transaction: either every row is saved or none is.
     *
     * @return number of rows saved
     */
    public int insertBatch(long runId, List<RequestLogEntry> entries) {
        if (entries.isEmpty()) {
            return 0;
        }
        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false); // start a transaction
            try (PreparedStatement ps = connection.prepareStatement(INSERT)) {
                for (RequestLogEntry entry : entries) {
                    ps.setLong(1, runId);
                    ps.setString(2, entry.userId());
                    ps.setLong(3, entry.timestamp().toEpochMilli());
                    ps.setInt(4, entry.statusCode());
                    ps.addBatch();
                }
                ps.executeBatch();
                connection.commit();
                return entries.size();
            } catch (SQLException | RuntimeException e) {
                connection.rollback(); // undo the partial batch
                throw e;
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not save " + entries.size() + " request log rows for run "
                    + runId + ": " + e.getMessage(), e);
        }
    }

    /** All entries of a run, oldest first. */
    public List<RequestLogEntry> findByRun(long runId) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(SELECT_BY_RUN)) {
            ps.setLong(1, runId);
            try (ResultSet rs = ps.executeQuery()) {
                List<RequestLogEntry> entries = new ArrayList<>();
                while (rs.next()) {
                    entries.add(new RequestLogEntry(
                            rs.getLong("id"),
                            rs.getLong("run_id"),
                            rs.getString("user_id"),
                            Instant.ofEpochMilli(rs.getLong("timestamp")),
                            rs.getInt("status_code")));
                }
                return entries;
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not load request log for run " + runId + ": " + e.getMessage(), e);
        }
    }

    public long countByRun(long runId) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(COUNT_BY_RUN)) {
            ps.setLong(1, runId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not count request log for run " + runId + ": " + e.getMessage(), e);
        }
    }

    /** Accepted/rejected counts per second of a run, for the history chart. */
    public List<TimeBucket> countsPerSecond(long runId, Instant runStartedAt) {
        try (Connection connection = db.getConnection();
             PreparedStatement ps = connection.prepareStatement(COUNTS_PER_SECOND)) {
            ps.setLong(1, runStartedAt.toEpochMilli());
            ps.setLong(2, runId);
            try (ResultSet rs = ps.executeQuery()) {
                List<TimeBucket> buckets = new ArrayList<>();
                while (rs.next()) {
                    buckets.add(new TimeBucket(rs.getLong("second"), rs.getLong("accepted"), rs.getLong("rejected")));
                }
                return buckets;
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not load per-second counts for run " + runId + ": " + e.getMessage(), e);
        }
    }

    /** Deletes every entry of a run; returns how many rows were removed. */
    public int deleteByRun(long runId) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(DELETE_BY_RUN)) {
            ps.setLong(1, runId);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new PersistenceException("Could not delete request log for run " + runId + ": " + e.getMessage(), e);
        }
    }
}
