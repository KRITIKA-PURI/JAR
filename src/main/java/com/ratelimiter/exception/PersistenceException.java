package com.ratelimiter.exception;

/**
 * Wraps database errors (for example an {@code SQLException}) from the DAO layer,
 * so the rest of the application does not depend on JDBC types.
 */
public class PersistenceException extends RateLimiterException {

    private static final long serialVersionUID = 1L;

    public PersistenceException(String message) {
        super(message);
    }

    public PersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
