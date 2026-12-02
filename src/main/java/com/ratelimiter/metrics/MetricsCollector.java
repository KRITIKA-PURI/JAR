package com.ratelimiter.metrics;

import com.ratelimiter.model.RequestLogEntry;
import com.ratelimiter.server.ApiRequest;
import com.ratelimiter.server.ApiResponse;
import com.ratelimiter.server.ResponseListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Thread-safe counters for every response, feeding the dashboard and the DAOs.
 *
 * <p>Many client threads call {@link #onResponse} at once while the dashboard reads
 * from another thread, so nothing here uses a lock:
 * <ul>
 *   <li>{@link LongAdder} for running totals: very cheap to increment from many threads.</li>
 *   <li>A {@link ConcurrentHashMap} of per-user counters, created atomically with computeIfAbsent.</li>
 *   <li>{@link AtomicLong} for the chart's interval counters, because
 *       {@code getAndSet(0)} reads and resets in one atomic step, so no request is lost
 *       or counted twice between two chart points.</li>
 * </ul>
 */
public class MetricsCollector implements ResponseListener {

    private final LongAdder accepted = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final Map<String, UserCounter> perUser = new ConcurrentHashMap<>();
    private final AtomicLong intervalAccepted = new AtomicLong();
    private final AtomicLong intervalRejected = new AtomicLong();

    /**
     * Responses waiting to be written to the request_log table. Client threads add,
     * the persistence thread removes; ConcurrentLinkedQueue needs no lock for that.
     */
    private final Queue<RequestLogEntry> pendingLog = new ConcurrentLinkedQueue<>();
    private volatile boolean recordRequests;

    @Override
    public void onResponse(ApiRequest request, ApiResponse response) {
        if (recordRequests) {
            pendingLog.add(RequestLogEntry.pending(response.userId(), response.timestamp(), response.statusCode()));
        }
        UserCounter user = perUser.computeIfAbsent(response.userId(), id -> new UserCounter());
        if (response.isAccepted()) {
            accepted.increment();
            user.accepted.increment();
            intervalAccepted.incrementAndGet();
        } else {
            rejected.increment();
            user.rejected.increment();
            intervalRejected.incrementAndGet();
        }
    }

    /** Counts since the previous call (used once per chart tick). */
    public IntervalCounts takeInterval() {
        return new IntervalCounts(intervalAccepted.getAndSet(0), intervalRejected.getAndSet(0));
    }

    /** Current totals and per-user counts, sorted by user id. */
    public MetricsSnapshot snapshot() {
        List<UserStats> users = new ArrayList<>();
        perUser.forEach((id, c) -> users.add(new UserStats(id, c.accepted.sum(), c.rejected.sum())));
        users.sort(UserStats.BY_USER_ID);
        return new MetricsSnapshot(accepted.sum(), rejected.sum(), users);
    }

    /** Turns on (or off) buffering of every response for the request_log table. */
    public void setRecordRequests(boolean record) {
        this.recordRequests = record;
    }

    /** Removes and returns up to {@code max} buffered responses, oldest first. */
    public List<RequestLogEntry> drainPendingLog(int max) {
        List<RequestLogEntry> batch = new ArrayList<>(Math.min(max, 1024));
        RequestLogEntry entry;
        while (batch.size() < max && (entry = pendingLog.poll()) != null) {
            batch.add(entry);
        }
        return batch;
    }

    /** Clears the totals and per-user counts (used when a new run starts). */
    public void reset() {
        accepted.reset();
        rejected.reset();
        perUser.clear();
    }

    /** Mutable per-user counters; only ever touched through LongAdder methods. */
    private static final class UserCounter {
        private final LongAdder accepted = new LongAdder();
        private final LongAdder rejected = new LongAdder();
    }
}
