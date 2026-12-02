package com.ratelimiter.exception;

/**
 * Thrown when a configuration value (from config.properties or from the dashboard)
 * is missing in a way that cannot be defaulted, malformed, or out of range.
 */
public class InvalidConfigException extends RateLimiterException {

    private static final long serialVersionUID = 1L;

    public InvalidConfigException(String message) {
        super(message);
    }

    public InvalidConfigException(String message, Throwable cause) {
        super(message, cause);
    }
}
