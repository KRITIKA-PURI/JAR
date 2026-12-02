package com.ratelimiter.store;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryRateLimitStoreTest {

    @Test
    void getOrCreateCreatesOnceThenReturnsTheSameObject() {
        RateLimitStore<String, StringBuilder> store = new InMemoryRateLimitStore<>();
        AtomicInteger created = new AtomicInteger();

        StringBuilder first = store.getOrCreate("alice", k -> { created.incrementAndGet(); return new StringBuilder(); });
        StringBuilder second = store.getOrCreate("alice", k -> { created.incrementAndGet(); return new StringBuilder(); });

        assertSame(first, second);
        assertEquals(1, created.get());
    }

    @Test
    void getRemoveClearSizeAndKeys() {
        RateLimitStore<String, Integer> store = new InMemoryRateLimitStore<>();
        assertTrue(store.get("alice").isEmpty());

        store.getOrCreate("alice", k -> 1);
        store.getOrCreate("bob", k -> 2);
        assertEquals(2, store.size());
        assertEquals(Set.of("alice", "bob"), store.keys());
        assertEquals(1, store.get("alice").orElseThrow());

        store.remove("alice");
        assertEquals(Set.of("bob"), store.keys());

        store.clear();
        assertEquals(0, store.size());
    }
}
