package com.ratelimiter.server;

import java.time.Instant;
import java.util.Objects;

/**
 * One simulated API call.
 *
 * @param userId    who is calling (the rate limit is applied per user)
 * @param endpoint  which endpoint is called, e.g. "/api/data" (informational only)
 * @param timestamp when the client sent the request
 */
public record ApiRequest(String userId, String endpoint, Instant timestamp) {

    public ApiRequest {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId must not be null or blank");
        }
        Objects.requireNonNull(endpoint, "endpoint");
        Objects.requireNonNull(timestamp, "timestamp");
    }
}
