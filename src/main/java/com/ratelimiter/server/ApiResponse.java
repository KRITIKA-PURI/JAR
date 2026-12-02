package com.ratelimiter.server;

import java.time.Instant;
import java.util.Objects;

/**
 * The simulated server's answer to one {@link ApiRequest}.
 *
 * @param statusCode 200 (OK) or 429 (Too Many Requests)
 * @param message    short human-readable reason
 * @param userId     the caller
 * @param timestamp  when the server answered
 */
public record ApiResponse(int statusCode, String message, String userId, Instant timestamp) {

    public static final int OK = 200;
    public static final int TOO_MANY_REQUESTS = 429;

    public ApiResponse {
        if (statusCode != OK && statusCode != TOO_MANY_REQUESTS) {
            throw new IllegalArgumentException("Unsupported status code: " + statusCode);
        }
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(timestamp, "timestamp");
    }

    public static ApiResponse ok(String userId, Instant timestamp) {
        return new ApiResponse(OK, "OK", userId, timestamp);
    }

    public static ApiResponse tooManyRequests(String userId, Instant timestamp) {
        return new ApiResponse(TOO_MANY_REQUESTS, "Too Many Requests", userId, timestamp);
    }

    public boolean isAccepted() {
        return statusCode == OK;
    }
}
