package com.ratelimiter.model;

import java.time.Instant;
import java.util.Objects;

/**
 * One row of the {@code request_log} table: the outcome of a single request.
 *
 * @param id         database id (0 until saved)
 * @param runId      the run it belongs to (0 until saved)
 * @param userId     who sent it
 * @param timestamp  when it was answered
 * @param statusCode 200 or 429
 */
public record RequestLogEntry(long id, long runId, String userId, Instant timestamp, int statusCode) {

    public RequestLogEntry {
        Objects.requireNonNull(timestamp, "timestamp");
    }

    /** An entry that has not been saved yet (no id, no run). */
    public static RequestLogEntry pending(String userId, Instant timestamp, int statusCode) {
        return new RequestLogEntry(0, 0, userId, timestamp, statusCode);
    }
}
