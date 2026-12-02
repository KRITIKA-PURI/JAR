package com.ratelimiter.core;

import com.ratelimiter.store.InMemoryRateLimitStore;
import com.ratelimiter.store.RateLimitStore;

import java.time.Clock;

/**
 * Token Bucket.
 *
 * <p>Each user has a bucket holding up to {@code capacity} tokens. Tokens are added
 * at {@code refillPerSecond}, and every request spends one token. If the bucket is
 * empty the request is rejected.
 *
 * <p>A new (or long-idle) user starts with a full bucket, so they can send a burst
 * of up to {@code capacity} requests at once; after that they are held to the
 * steady refill rate.
 *
 * <p>Refilling is "lazy": instead of a background timer we work out, on each request,
 * how many tokens were earned since the last request. Tokens are stored as a double
 * so that partial tokens are not lost between requests.
 */
public class TokenBucketLimiter extends AbstractRateLimiter<TokenBucketLimiter.BucketState> {

    private final int capacity;
    private final double refillPerSecond;

    public TokenBucketLimiter(int capacity, double refillPerSecond, Clock clock) {
        this(capacity, refillPerSecond, clock, new InMemoryRateLimitStore<>());
    }

    public TokenBucketLimiter(int capacity, double refillPerSecond, Clock clock,
                              RateLimitStore<String, BucketState> store) {
        super(clock, store);
        this.capacity = requirePositive(capacity, "capacity");
        this.refillPerSecond = requirePositive(refillPerSecond, "refillPerSecond");
    }

    @Override
    protected BucketState createState(long nowMillis) {
        return new BucketState(capacity, nowMillis); // start full
    }

    @Override
    protected boolean tryAcquire(BucketState state, long nowMillis) {
        refill(state, nowMillis);
        if (state.tokens >= 1.0) {
            state.tokens -= 1.0;
            return true;
        }
        return false;
    }

    /** Adds the tokens earned since the last refill, never going above capacity. */
    private void refill(BucketState state, long nowMillis) {
        long elapsedMillis = Math.max(0, nowMillis - state.lastRefillMillis); // guard against clock going back
        double earned = elapsedMillis * refillPerSecond / 1000.0;
        state.tokens = Math.min(capacity, state.tokens + earned);
        state.lastRefillMillis = nowMillis;
    }

    @Override
    public AlgorithmType getType() {
        return AlgorithmType.TOKEN;
    }

    public int getCapacity() {
        return capacity;
    }

    public double getRefillPerSecond() {
        return refillPerSecond;
    }

    @Override
    public String toString() {
        return getName() + " [capacity=" + capacity + ", refillPerSecond=" + refillPerSecond + "]";
    }

    /** Per-user state: current token count and when we last topped it up. */
    public static final class BucketState {
        private double tokens;
        private long lastRefillMillis;

        private BucketState(double tokens, long lastRefillMillis) {
            this.tokens = tokens;
            this.lastRefillMillis = lastRefillMillis;
        }
    }
}
