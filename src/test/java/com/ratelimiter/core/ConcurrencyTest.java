package com.ratelimiter.core;

import com.ratelimiter.testutil.MutableClock;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Hammers each algorithm from many threads at the same instant and checks that
 * exactly the allowed number of requests get through: never more (no race lets
 * two threads take the same slot) and never fewer.
 *
 * <p>The clock is frozen, so no refill/leak/window change happens during the test
 * and the expected count is exact.
 */
class ConcurrencyTest {

    private static final int LIMIT = 100;
    private static final int THREADS = 50;
    private static final int REQUESTS_PER_THREAD = 40; // 2000 attempts vs a limit of 100

    /** Same limit for every algorithm, so the expected result is the same. */
    private static final RateLimiterSettings SETTINGS =
            new RateLimiterSettings(LIMIT, 60, LIMIT, 1.0, LIMIT, 1.0);

    @ParameterizedTest
    @EnumSource(AlgorithmType.class)
    @Timeout(30)
    void manyThreadsOneUserNeverExceedLimit(AlgorithmType type) throws Exception {
        RateLimiter limiter = RateLimiterFactory.create(type, SETTINGS, new MutableClock());

        int accepted = runConcurrently(limiter, threadIndex -> "shared-user");

        assertEquals(LIMIT, accepted, type + " accepted the wrong number of requests");
    }

    @ParameterizedTest
    @EnumSource(AlgorithmType.class)
    @Timeout(30)
    void manyThreadsManyUsersEachGetTheirOwnLimit(AlgorithmType type) throws Exception {
        RateLimiter limiter = RateLimiterFactory.create(type, SETTINGS, new MutableClock());
        int users = 5; // 10 threads per user, 400 attempts per user

        int accepted = runConcurrently(limiter, threadIndex -> "user-" + (threadIndex % users));

        assertEquals(LIMIT * users, accepted, type + " accepted the wrong number of requests");
    }

    /**
     * Starts all threads, releases them at the same moment with a latch,
     * and returns the total number of accepted requests.
     */
    private static int runConcurrently(RateLimiter limiter, java.util.function.IntFunction<String> userForThread)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger accepted = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < THREADS; t++) {
                String userId = userForThread.apply(t);
                futures.add(pool.submit(() -> {
                    startGate.await(); // wait so all threads start together
                    for (int i = 0; i < REQUESTS_PER_THREAD; i++) {
                        if (limiter.allowRequest(userId)) {
                            accepted.incrementAndGet();
                        }
                    }
                    return null;
                }));
            }
            startGate.countDown();
            for (Future<?> future : futures) {
                future.get(); // rethrows any exception from a worker thread
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
        return accepted.get();
    }
}
