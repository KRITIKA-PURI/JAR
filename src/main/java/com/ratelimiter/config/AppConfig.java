package com.ratelimiter.config;

import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.simulation.LoadProfile;
import com.ratelimiter.simulation.LoadSettings;

import java.time.Duration;
import java.util.Objects;

/**
 * The whole application configuration, already validated by {@link ConfigLoader}.
 *
 * @param algorithm         which algorithm to start with
 * @param limiter           numbers for the rate-limiting algorithms
 * @param clientCount       number of concurrent simulated clients
 * @param profile           load profile
 * @param requestsPerSecond base request rate per client
 * @param durationSeconds   length of one simulation run
 * @param dbUrl             JDBC URL of the SQLite database
 * @param logFile           path of the log file
 */
public record AppConfig(AlgorithmType algorithm,
                        RateLimiterSettings limiter,
                        int clientCount,
                        LoadProfile profile,
                        double requestsPerSecond,
                        int durationSeconds,
                        String dbUrl,
                        String logFile) {

    public AppConfig {
        Objects.requireNonNull(algorithm, "algorithm");
        Objects.requireNonNull(limiter, "limiter");
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(dbUrl, "dbUrl");
        Objects.requireNonNull(logFile, "logFile");
    }

    /** The simulation part of the config as a {@link LoadSettings}. */
    public LoadSettings loadSettings() {
        return new LoadSettings(clientCount, requestsPerSecond, profile, Duration.ofSeconds(durationSeconds));
    }
}
