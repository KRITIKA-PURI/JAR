package com.ratelimiter.exception;

/**
 * Base class for all custom exceptions in this project.
 *
 * <p>It is unchecked so that callers are not forced to wrap every call in try/catch,
 * but callers that care (the dashboard, the simulation) can catch this one type
 * to handle any project-specific failure.
 */
public class RateLimiterException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RateLimiterException(String message) {
        super(message);
    }

    public RateLimiterException(String message, Throwable cause) {
        super(message, cause);
    }
}
