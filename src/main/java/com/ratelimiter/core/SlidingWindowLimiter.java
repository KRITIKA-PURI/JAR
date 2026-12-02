package com.ratelimiter.core;

import com.ratelimiter.store.InMemoryRateLimitStore;
import com.ratelimiter.store.RateLimitStore;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Sliding Window (log of timestamps).
 *
 * <p>For each user we remember the times of their accepted requests in a Deque,
 * oldest first. A new request is allowed if fewer than {@code maxRequests} of those
 * timestamps fall inside the last {@code window} (the window "slides" with the clock).
 *
 * <p>Unlike the fixed window there are no boundaries to exploit: in any period of
 * length {@code window}, at most {@code maxRequests} requests are accepted.
 * Only accepted requests are recorded, so the deque never holds more than
 * {@code maxRequests} entries per user.
 */
public class SlidingWindowLimiter extends AbstractRateLimiter<SlidingWindowLimiter.WindowState> {

    private final int maxRequests;
    private final long windowMillis;

    public SlidingWindowLimiter(int maxRequests, Duration window, Clock clock) {
        this(maxRequests, window, clock, new InMemoryRateLimitStore<>());
    }

    public SlidingWindowLimiter(int maxRequests, Duration window, Clock clock,
                                RateLimitStore<String, WindowState> store) {
        super(clock, store);
        this.maxRequests = requirePositive(maxRequests, "maxRequests");
        this.windowMillis = requirePositiveMillis(window, "window");
    }

    @Override
    protected WindowState createState(long nowMillis) {
        return new WindowState();
    }

    @Override
    protected boolean tryAcquire(WindowState state, long nowMillis) {
        // Drop timestamps that are now outside the window. A request made exactly
        // `window` ago has just expired, hence "<=".
        long oldestAllowed = nowMillis - windowMillis;
        Deque<Long> timestamps = state.timestamps;
        while (!timestamps.isEmpty() && timestamps.peekFirst() <= oldestAllowed) {
            timestamps.pollFirst();
        }
        if (timestamps.size() < maxRequests) {
            timestamps.addLast(nowMillis);
            return true;
        }
        return false;
    }

    @Override
    public AlgorithmType getType() {
        return AlgorithmType.SLIDING;
    }

    public int getMaxRequests() {
        return maxRequests;
    }

    public Duration getWindow() {
        return Duration.ofMillis(windowMillis);
    }

    @Override
    public String toString() {
        return getName() + " [max=" + maxRequests + ", window=" + getWindow() + "]";
    }

    /** Per-user state: timestamps (epoch millis) of accepted requests, oldest first. */
    public static final class WindowState {
        private final Deque<Long> timestamps = new ArrayDeque<>();

        private WindowState() {
        }
    }
}
