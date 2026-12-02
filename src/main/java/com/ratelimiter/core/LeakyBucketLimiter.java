package com.ratelimiter.core;

import com.ratelimiter.store.InMemoryRateLimitStore;
import com.ratelimiter.store.RateLimitStore;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Leaky Bucket (as a queue).
 *
 * <p>Each user has a bounded queue of size {@code capacity}. An accepted request
 * joins the queue, and the queue is processed ("leaks") at a constant
 * {@code leakPerSecond}. A request that arrives while the queue is full is rejected.
 * This smooths traffic: however bursty the input, requests leave the bucket at a
 * steady rate.
 *
 * <p>Like the token bucket, leaking is worked out lazily on each request from the
 * time that has passed, rather than by a background thread. The queue stores the
 * arrival time of each waiting request.
 */
public class LeakyBucketLimiter extends AbstractRateLimiter<LeakyBucketLimiter.QueueState> {

    private final int capacity;
    private final double leakPerSecond;

    public LeakyBucketLimiter(int capacity, double leakPerSecond, Clock clock) {
        this(capacity, leakPerSecond, clock, new InMemoryRateLimitStore<>());
    }

    public LeakyBucketLimiter(int capacity, double leakPerSecond, Clock clock,
                              RateLimitStore<String, QueueState> store) {
        super(clock, store);
        this.capacity = requirePositive(capacity, "capacity");
        this.leakPerSecond = requirePositive(leakPerSecond, "leakPerSecond");
    }

    @Override
    protected QueueState createState(long nowMillis) {
        return new QueueState(nowMillis);
    }

    @Override
    protected boolean tryAcquire(QueueState state, long nowMillis) {
        leak(state, nowMillis);
        if (state.queue.size() < capacity) {
            state.queue.addLast(nowMillis);
            return true;
        }
        return false;
    }

    /**
     * Removes the requests that have been processed since the last leak.
     *
     * <p>Only whole requests can leave the queue. If, say, 1.6 requests' worth of time
     * has passed, we remove 1 and move {@code lastLeakMillis} forward by exactly one
     * request's worth of time (not to "now"), so the leftover 0.6 still counts next time.
     */
    private void leak(QueueState state, long nowMillis) {
        if (state.queue.isEmpty()) {
            // Nothing is waiting, so nothing is being processed: restart the leak timer.
            state.lastLeakMillis = nowMillis;
            return;
        }
        long elapsedMillis = Math.max(0, nowMillis - state.lastLeakMillis);
        long leaked = (long) Math.floor(elapsedMillis * leakPerSecond / 1000.0);
        if (leaked <= 0) {
            return;
        }
        for (long i = 0; i < leaked && !state.queue.isEmpty(); i++) {
            state.queue.pollFirst();
        }
        if (state.queue.isEmpty()) {
            state.lastLeakMillis = nowMillis;
        } else {
            state.lastLeakMillis += Math.round(leaked * 1000.0 / leakPerSecond);
        }
    }

    /**
     * Current queue length for a user (after leaking up to now).
     * Returns 0 for a user that has never sent a request.
     */
    public int getQueueSize(String userId) {
        return findState(userId).map(state -> {
            synchronized (state) {
                leak(state, getClock().millis());
                return state.queue.size();
            }
        }).orElse(0);
    }

    @Override
    public AlgorithmType getType() {
        return AlgorithmType.LEAKY;
    }

    public int getCapacity() {
        return capacity;
    }

    public double getLeakPerSecond() {
        return leakPerSecond;
    }

    @Override
    public String toString() {
        return getName() + " [capacity=" + capacity + ", leakPerSecond=" + leakPerSecond + "]";
    }

    /** Per-user state: arrival times of waiting requests, and when we last leaked. */
    public static final class QueueState {
        private final Deque<Long> queue = new ArrayDeque<>();
        private long lastLeakMillis;

        private QueueState(long lastLeakMillis) {
            this.lastLeakMillis = lastLeakMillis;
        }
    }
}
