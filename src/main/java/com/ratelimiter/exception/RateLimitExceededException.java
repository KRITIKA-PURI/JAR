package com.ratelimiter.exception;

/**
 * Thrown by {@code RateLimiter.acquire(userId)} when a user has used up their allowance.
 * The simulated server turns this into an HTTP 429 response.
 */
public class RateLimitExceededException extends RateLimiterException {

    private static final long serialVersionUID = 1L;

    private final String userId;
    private final String algorithm;

    public RateLimitExceededException(String userId, String algorithm) {
        super("Rate limit exceeded for user '" + userId + "' (" + algorithm + ")");
        this.userId = userId;
        this.algorithm = algorithm;
    }

    public String getUserId() {
        return userId;
    }

    public String getAlgorithm() {
        return algorithm;
    }
}
