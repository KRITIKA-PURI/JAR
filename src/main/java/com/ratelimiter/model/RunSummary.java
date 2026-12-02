package com.ratelimiter.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One row of the {@code simulation_run} table: one algorithm's run and its totals.
 *
 * @param id            database id (0 until saved)
 * @param algorithm     algorithm display name, e.g. "Token Bucket"
 * @param startedAt     when the run started
 * @param endedAt       when it ended, or null while it is still running
 * @param totalRequests accepted + rejected
 * @param accepted      requests answered 200
 * @param rejected      requests answered 429
 */
public record RunSummary(long id,
                         String algorithm,
                         Instant startedAt,
                         Instant endedAt,
                         long totalRequests,
                         long accepted,
                         long rejected) {

    public RunSummary {
        Objects.requireNonNull(algorithm, "algorithm");
        Objects.requireNonNull(startedAt, "startedAt");
    }

    /** A new, unsaved run that has just started. */
    public static RunSummary started(String algorithm, Instant startedAt) {
        return new RunSummary(0, algorithm, startedAt, null, 0, 0, 0);
    }

    public RunSummary withId(long newId) {
        return new RunSummary(newId, algorithm, startedAt, endedAt, totalRequests, accepted, rejected);
    }

    /** This run, finished at {@code end} with the given counts. */
    public RunSummary finished(Instant end, long acceptedCount, long rejectedCount) {
        return new RunSummary(id, algorithm, startedAt, end, acceptedCount + rejectedCount, acceptedCount, rejectedCount);
    }

    /** How long the run lasted; empty while it is still running. */
    public Optional<Duration> duration() {
        return Optional.ofNullable(endedAt).map(end -> Duration.between(startedAt, end));
    }

    /** Accepted share in percent (0-100); 100 for a run with no requests. */
    public double acceptanceRate() {
        return totalRequests == 0 ? 100.0 : 100.0 * accepted / totalRequests;
    }
}
