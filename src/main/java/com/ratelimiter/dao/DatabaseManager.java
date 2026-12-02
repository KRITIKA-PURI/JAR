package com.ratelimiter.dao;

import com.ratelimiter.exception.PersistenceException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Opens JDBC connections to the SQLite database and creates the tables.
 *
 * <p>A new connection is opened for each DAO call and closed straight after
 * (try-with-resources). SQLite connections are cheap, and this keeps every DAO
 * method independent and safe to call from different threads.
 */
public class DatabaseManager {

    private static final Logger LOG = Logger.getLogger(DatabaseManager.class.getName());

    private static final String CREATE_RUN_TABLE = """
            CREATE TABLE IF NOT EXISTS simulation_run (
                id             INTEGER PRIMARY KEY AUTOINCREMENT,
                algorithm      TEXT    NOT NULL,
                started_at     INTEGER NOT NULL,  -- epoch milliseconds
                ended_at       INTEGER,           -- null while the run is in progress
                total_requests INTEGER NOT NULL DEFAULT 0,
                accepted       INTEGER NOT NULL DEFAULT 0,
                rejected       INTEGER NOT NULL DEFAULT 0
            )""";

    private static final String CREATE_LOG_TABLE = """
            CREATE TABLE IF NOT EXISTS request_log (
                id          INTEGER PRIMARY KEY AUTOINCREMENT,
                run_id      INTEGER NOT NULL REFERENCES simulation_run(id) ON DELETE CASCADE,
                user_id     TEXT    NOT NULL,
                timestamp   INTEGER NOT NULL,     -- epoch milliseconds
                status_code INTEGER NOT NULL CHECK (status_code IN (200, 429))
            )""";

    private static final String CREATE_LOG_INDEX =
            "CREATE INDEX IF NOT EXISTS idx_request_log_run ON request_log(run_id)";

    private final String url;

    public DatabaseManager(String url) {
        this.url = Objects.requireNonNull(url, "url");
    }

    /**
     * Opens a new connection with foreign keys switched on (SQLite has them off by
     * default, and we need them for ON DELETE CASCADE). The caller must close it.
     */
    public Connection getConnection() {
        try {
            Connection connection = DriverManager.getConnection(url);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
            return connection;
        } catch (SQLException e) {
            throw new PersistenceException("Could not open database " + url + ": " + e.getMessage(), e);
        }
    }

    /** Creates the tables and index if they do not exist yet. Safe to call every startup. */
    public void initSchema() {
        try (Connection connection = getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(CREATE_RUN_TABLE);
            statement.execute(CREATE_LOG_TABLE);
            statement.execute(CREATE_LOG_INDEX);
            LOG.info(() -> "Database ready: " + url);
        } catch (SQLException e) {
            throw new PersistenceException("Could not create database schema in " + url + ": " + e.getMessage(), e);
        }
    }

    public String getUrl() {
        return url;
    }
}
