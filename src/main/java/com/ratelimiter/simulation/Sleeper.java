package com.ratelimiter.simulation;

/**
 * Pauses the current thread. Normally {@code Thread::sleep}; tests pass a version
 * that just moves a fake clock forward, so a "10 second" run finishes instantly.
 */
@FunctionalInterface
public interface Sleeper {

    Sleeper REAL = Thread::sleep;

    void sleep(long millis) throws InterruptedException;
}
