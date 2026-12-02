package com.ratelimiter.model;

/**
 * Accepted and rejected counts for one second of a stored run (used by the history chart).
 *
 * @param second   seconds since the run started
 * @param accepted 200 responses in that second
 * @param rejected 429 responses in that second
 */
public record TimeBucket(long second, long accepted, long rejected) {
}
