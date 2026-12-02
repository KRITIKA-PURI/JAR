package com.ratelimiter.metrics;

/**
 * Accepted and rejected counts for one short interval (one point on the live chart).
 */
public record IntervalCounts(long accepted, long rejected) {

    public long total() {
        return accepted + rejected;
    }
}
