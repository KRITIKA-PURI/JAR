package com.ratelimiter.core;

import com.ratelimiter.exception.InvalidConfigException;
import com.ratelimiter.store.RateLimitStore;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * Shared logic for all four algorithms.
 *
 * <p>Each algorithm keeps one small state object per user (type {@code S}) in a
 * {@link RateLimitStore}. This class handles the parts every algorithm needs:
 * input validation, looking up the user's state, reading the clock, and locking.
 * Subclasses only implement {@link #createState} and {@link #tryAcquire}.
 *
 * <h2>Thread-safety</h2>
 * <ol>
 *   <li>The store's {@code getOrCreate} is atomic, so two threads sending the first
 *       request for a user at the same moment still share a single state object.</li>
 *   <li>We then lock on that user's state object while reading and updating it.
 *       The check ("is there room?") and the update ("count this request") happen
 *       as one step, so two threads can never both take the last free slot.</li>
 *   <li>Locking per user (not one global lock) means requests from different users
 *       never wait for each other.</li>
 * </ol>
 *
 * <h2>Time</h2>
 * Time comes from an injected {@link Clock}, so tests can control it exactly.
 * The clock is read <em>inside</em> the lock: otherwise a thread could read an older
 * time, get the lock after another thread with a newer time, and see time going backwards.
 *
 * @param <S> the per-user state type for this algorithm
 */
public abstract class AbstractRateLimiter<S> implements RateLimiter {

    private final Clock clock;
    private final RateLimitStore<String, S> store;

    protected AbstractRateLimiter(Clock clock, RateLimitStore<String, S> store) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.store = Objects.requireNonNull(store, "store must not be null");
    }

    @Override
    public final boolean allowRequest(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId must not be null or blank");
        }
        S state = store.getOrCreate(userId, id -> createState(clock.millis()));
        synchronized (state) {
            long nowMillis = clock.millis();
            return tryAcquire(state, nowMillis);
        }
    }

    @Override
    public void reset() {
        store.clear();
    }

    /** Creates a fresh state object for a user seen for the first time. */
    protected abstract S createState(long nowMillis);

    /**
     * Decides whether to accept one request and updates the state.
     * Always called while holding the lock on {@code state}.
     */
    protected abstract boolean tryAcquire(S state, long nowMillis);

    /** Looks up a user's state without creating it. */
    protected Optional<S> findState(String userId) {
        return store.get(userId);
    }

    protected Clock getClock() {
        return clock;
    }

    // ---- small validation helpers used by subclass constructors ----

    protected static int requirePositive(int value, String name) {
        if (value <= 0) {
            throw new InvalidConfigException(name + " must be greater than 0, but was " + value);
        }
        return value;
    }

    protected static double requirePositive(double value, String name) {
        if (!(value > 0) || Double.isInfinite(value)) { // also rejects NaN
            throw new InvalidConfigException(name + " must be a positive number, but was " + value);
        }
        return value;
    }

    protected static long requirePositiveMillis(Duration duration, String name) {
        Objects.requireNonNull(duration, name + " must not be null");
        long millis = duration.toMillis();
        if (millis <= 0) {
            throw new InvalidConfigException(name + " must be at least 1 ms, but was " + duration);
        }
        return millis;
    }
}
