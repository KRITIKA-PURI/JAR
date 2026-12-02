package com.ratelimiter.metrics;

import java.util.List;

/**
 * A consistent-enough copy of the counters at one moment, safe to hand to the UI.
 *
 * @param accepted total 200 responses
 * @param rejected total 429 responses
 * @param users    per-user counts, sorted by user id
 */
public record MetricsSnapshot(long accepted, long rejected, List<UserStats> users) {

    public MetricsSnapshot {
        users = List.copyOf(users);
    }

    public long total() {
        return accepted + rejected;
    }

    /** Accepted share in percent (0-100); 100 when there have been no requests yet. */
    public double acceptanceRate() {
        return total() == 0 ? 100.0 : 100.0 * accepted / total();
    }
}
