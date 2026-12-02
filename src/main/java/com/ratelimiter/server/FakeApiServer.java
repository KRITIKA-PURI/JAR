package com.ratelimiter.server;

import com.ratelimiter.core.RateLimiter;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A simulated API server with the rate limiter in front of it.
 *
 * <p>Request flow: the rate limiter checks every request first. Accepted requests
 * reach the server and get HTTP 200; rejected ones get HTTP 429 and never reach it.
 *
 * <p>Thread-safety: many client threads call {@link #handle} at once. The current
 * limiter is held in an {@link AtomicReference} so the dashboard can swap it at
 * runtime without locking; each request reads the reference once, so a request is
 * always judged entirely by one limiter even if a switch happens at the same moment.
 */
public class FakeApiServer {

    private static final Logger LOG = Logger.getLogger(FakeApiServer.class.getName());

    private final AtomicReference<RateLimiter> limiter;
    private final Clock clock;
    private final List<ResponseListener> listeners = new CopyOnWriteArrayList<>();

    /** Users whose last request was rejected; used to log "blocked" / "recovered" once per change. */
    private final Set<String> blockedUsers = ConcurrentHashMap.newKeySet();

    /** Requests that actually reached the server (i.e. accepted ones). */
    private final LongAdder processed = new LongAdder();

    public FakeApiServer(RateLimiter limiter, Clock clock) {
        this.limiter = new AtomicReference<>(Objects.requireNonNull(limiter, "limiter"));
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public FakeApiServer(RateLimiter limiter) {
        this(limiter, Clock.systemUTC());
    }

    /** Runs one request through the rate limiter and returns 200 or 429. */
    public ApiResponse handle(ApiRequest request) {
        Objects.requireNonNull(request, "request");
        String userId = request.userId();
        RateLimiter current = limiter.get(); // read once: see class comment

        ApiResponse response;
        if (current.allowRequest(userId)) {
            processed.increment(); // the "real work" of the fake server
            response = ApiResponse.ok(userId, clock.instant());
            if (blockedUsers.remove(userId)) {
                LOG.fine(() -> "User " + userId + " recovered: requests accepted again (" + current.getName() + ")");
            }
        } else {
            response = ApiResponse.tooManyRequests(userId, clock.instant());
            if (blockedUsers.add(userId)) {
                LOG.fine(() -> "Limit breached by " + userId + ": returning 429 (" + current.getName() + ")");
            }
        }
        notifyListeners(request, response);
        return response;
    }

    /**
     * Swaps in a new limiter (for example a different algorithm). The new limiter
     * brings its own empty state, so every user starts fresh.
     */
    public void switchLimiter(RateLimiter newLimiter) {
        Objects.requireNonNull(newLimiter, "newLimiter");
        RateLimiter old = limiter.getAndSet(newLimiter);
        blockedUsers.clear();
        LOG.info(() -> "Algorithm switched: " + old.getName() + " -> " + newLimiter);
    }

    public RateLimiter getLimiter() {
        return limiter.get();
    }

    public void addListener(ResponseListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void removeListener(ResponseListener listener) {
        listeners.remove(listener);
    }

    public long getProcessedCount() {
        return processed.sum();
    }

    private void notifyListeners(ApiRequest request, ApiResponse response) {
        for (ResponseListener listener : listeners) {
            try {
                listener.onResponse(request, response);
            } catch (RuntimeException e) {
                // A broken listener must not break request handling.
                LOG.log(Level.SEVERE, "Response listener failed", e);
            }
        }
    }
}
