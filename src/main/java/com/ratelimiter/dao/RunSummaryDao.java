package com.ratelimiter.dao;

import com.ratelimiter.exception.PersistenceException;
import com.ratelimiter.model.RunSummary;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * CRUD for the {@code simulation_run} table.
 * Every method uses a PreparedStatement and wraps SQLException in {@link PersistenceException}.
 */
public class RunSummaryDao {

    // RETURNING gives back the new id. (sqlite-jdbc 3.43+ no longer supports getGeneratedKeys.)
    private static final String INSERT = """
            INSERT INTO simulation_run (algorithm, started_at, ended_at, total_requests, accepted, rejected)
            VALUES (?, ?, ?, ?, ?, ?)
            RETURNING id""";
    private static final String UPDATE = """
            UPDATE simulation_run
               SET algorithm = ?, started_at = ?, ended_at = ?, total_requests = ?, accepted = ?, rejected = ?
             WHERE id = ?""";
    private static final String SELECT_COLUMNS =
            "SELECT id, algorithm, started_at, ended_at, total_requests, accepted, rejected FROM simulation_run";
    private static final String SELECT_BY_ID = SELECT_COLUMNS + " WHERE id = ?";
    private static final String SELECT_ALL = SELECT_COLUMNS + " ORDER BY started_at DESC, id DESC";
    private static final String DELETE = "DELETE FROM simulation_run WHERE id = ?";

    private final DatabaseManager db;

    public RunSummaryDao(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** Saves a new run and returns it with its generated id. */
    public RunSummary insert(RunSummary run) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(INSERT)) {
            bindColumns(ps, run);
            try (ResultSet keys = ps.executeQuery()) {
                if (!keys.next()) {
                    throw new PersistenceException("No id returned when saving run " + run.algorithm());
                }
                return run.withId(keys.getLong(1));
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not save run: " + e.getMessage(), e);
        }
    }

    /** Overwrites an existing run (used to store its end time and totals). */
    public void update(RunSummary run) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(UPDATE)) {
            bindColumns(ps, run);
            ps.setLong(7, run.id());
            if (ps.executeUpdate() == 0) {
                throw new PersistenceException("Run " + run.id() + " does not exist");
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not update run " + run.id() + ": " + e.getMessage(), e);
        }
    }

    public Optional<RunSummary> findById(long id) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(SELECT_BY_ID)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new PersistenceException("Could not load run " + id + ": " + e.getMessage(), e);
        }
    }

    /** All runs, newest first. */
    public List<RunSummary> findAll() {
        try (Connection connection = db.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            List<RunSummary> runs = new ArrayList<>();
            while (rs.next()) {
                runs.add(map(rs));
            }
            return runs;
        } catch (SQLException e) {
            throw new PersistenceException("Could not load runs: " + e.getMessage(), e);
        }
    }

    /** Deletes a run; its request_log rows go with it (ON DELETE CASCADE). */
    public boolean delete(long id) {
        try (Connection connection = db.getConnection(); PreparedStatement ps = connection.prepareStatement(DELETE)) {
            ps.setLong(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new PersistenceException("Could not delete run " + id + ": " + e.getMessage(), e);
        }
    }

    /** Sets parameters 1-6 (every column except id), shared by INSERT and UPDATE. */
    private static void bindColumns(PreparedStatement ps, RunSummary run) throws SQLException {
        ps.setString(1, run.algorithm());
        ps.setLong(2, run.startedAt().toEpochMilli());
        if (run.endedAt() == null) {
            ps.setNull(3, Types.INTEGER);
        } else {
            ps.setLong(3, run.endedAt().toEpochMilli());
        }
        ps.setLong(4, run.totalRequests());
        ps.setLong(5, run.accepted());
        ps.setLong(6, run.rejected());
    }

    private static RunSummary map(ResultSet rs) throws SQLException {
        long endedMillis = rs.getLong("ended_at");
        Instant endedAt = rs.wasNull() ? null : Instant.ofEpochMilli(endedMillis);
        return new RunSummary(
                rs.getLong("id"),
                rs.getString("algorithm"),
                Instant.ofEpochMilli(rs.getLong("started_at")),
                endedAt,
                rs.getLong("total_requests"),
                rs.getLong("accepted"),
                rs.getLong("rejected"));
    }
}
