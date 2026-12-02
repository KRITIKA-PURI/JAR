package com.ratelimiter.core;

import com.ratelimiter.store.InMemoryRateLimitStore;
import com.ratelimiter.store.RateLimitStore;

import java.time.Clock;
import java.time.Duration;

/**
 * Fixed Window Counter.
 *
 * <p>Time is cut into back-to-back windows of equal length (for a 10 s window:
 * 0-10 s, 10-20 s, ...). Each user may make {@code maxRequests} requests per window.
 * When a new window starts, the count goes back to zero.
 *
 * <p>Known weakness: a user can send a full batch at the end of one window and
 * another full batch at the start of the next, so up to 2x the limit can pass
 * in a short time around a boundary. The sliding window fixes this.
 */
public class FixedWindowLimiter extends AbstractRateLimiter<FixedWindowLimiter.WindowState> {

    private final int maxRequests;
    private final long windowMillis;

    public FixedWindowLimiter(int maxRequests, Duration window, Clock clock) {
        this(maxRequests, window, clock, new InMemoryRateLimitStore<>());
    }

    public FixedWindowLimiter(int maxRequests, Duration window, Clock clock,
                              RateLimitStore<String, WindowState> store) {
        super(clock, store);
        this.maxRequests = requirePositive(maxRequests, "maxRequests");
        this.windowMillis = requirePositiveMillis(window, "window");
    }

    @Override
    protected WindowState createState(long nowMillis) {
        return new WindowState(windowStartFor(nowMillis));
    }

    @Override
    protected boolean tryAcquire(WindowState state, long nowMillis) {
        long currentWindowStart = windowStartFor(nowMillis);
        if (currentWindowStart != state.windowStart) {
            // We have moved into a new window: start counting from zero.
            state.windowStart = currentWindowStart;
            state.count = 0;
        }
        if (state.count < maxRequests) {
            state.count++;
            return true;
        }
        return false;
    }

    /**
     * Start of the window containing {@code nowMillis}. Windows are aligned to the
     * epoch, so every user shares the same boundaries (like "per calendar minute").
     */
    private long windowStartFor(long nowMillis) {
        return nowMillis - Math.floorMod(nowMillis, windowMillis);
    }

    @Override
    public AlgorithmType getType() {
        return AlgorithmType.FIXED;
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

    /** Per-user state: which window we are in and how many requests it has used. */
    public static final class WindowState {
        private long windowStart;
        private int count;

        private WindowState(long windowStart) {
            this.windowStart = windowStart;
        }
    }
}
