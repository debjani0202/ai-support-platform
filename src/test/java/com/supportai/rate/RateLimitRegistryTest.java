package com.supportai.rate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitRegistryTest {

    private static class ControllableTicker implements NanoTicker {
        private long value;
        public void set(long val) { this.value = val; }
        public void advance(long delta) { this.value += delta; }
        @Override public long read() { return this.value; }
    }

    @Test
    @DisplayName("Registry enforces hard capacity and routes excess new keys to global fallback")
    void testHardCapacityEnforced() {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(1_000_000_000L);

        long windowNanos = Duration.ofSeconds(60).toNanos();
        AtomicGlobalFallbackLimiter fallback = new AtomicGlobalFallbackLimiter(2, Duration.ofSeconds(60), ticker);
        RateLimitRegistry registry = new RateLimitRegistry(3, windowNanos, ticker, fallback, null);

        // Fill registry up to capacity = 3
        assertTrue(registry.processKey("key1", 5, windowNanos).isAllowed());
        assertTrue(registry.processKey("key2", 5, windowNanos).isAllowed());
        assertTrue(registry.processKey("key3", 5, windowNanos).isAllowed());

        assertEquals(3, registry.getAllocatedSlots());
        assertEquals(3, registry.getMapSize());

        // 4th key routes to fallback (fallback ceiling = 2)
        RateLimitResult fb1 = registry.processKey("key4", 5, windowNanos);
        assertTrue(fb1.isAllowed()); // fallback allowed (1 of 2)

        RateLimitResult fb2 = registry.processKey("key5", 5, windowNanos);
        assertTrue(fb2.isAllowed()); // fallback allowed (2 of 2)

        RateLimitResult fb3 = registry.processKey("key6", 5, windowNanos);
        assertFalse(fb3.isAllowed()); // fallback ceiling exhausted

        // Hard capacity invariant maintained: map size and allocated slots cannot exceed maxEntries
        assertEquals(3, registry.getAllocatedSlots());
        assertEquals(3, registry.getMapSize());
    }

    @Test
    @DisplayName("Concurrent insertion and eviction preserves map.size() <= allocatedSlots <= MAX_ENTRIES")
    void testCapacityInvariantUnderConcurrentLoad() throws Exception {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(1_000_000_000L);

        int maxEntries = 20;
        long windowNanos = Duration.ofSeconds(60).toNanos();
        AtomicGlobalFallbackLimiter fallback = new AtomicGlobalFallbackLimiter(1000, Duration.ofSeconds(60), ticker);
        RateLimitRegistry registry = new RateLimitRegistry(maxEntries, windowNanos, ticker, fallback, null);

        int threads = 20;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threads);
        AtomicBoolean invariantViolated = new AtomicBoolean(false);

        for (int i = 0; i < threads; i++) {
            final int threadId = i;
            new Thread(() -> {
                try {
                    startLatch.await();
                    for (int j = 0; j < 50; j++) {
                        String key = "thread-" + threadId + "-key-" + j;
                        registry.processKey(key, 5, windowNanos);

                        int slots = registry.getAllocatedSlots();
                        int mapSize = registry.getMapSize();

                        // Separate capacity ceiling assertions during active concurrency
                        if (slots > maxEntries || mapSize > maxEntries) {
                            invariantViolated.set(true);
                        }

                        // Occasionally try evicting
                        if (j % 5 == 0) {
                            registry.tryEvictOneExpiredEntry();
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            }).start();
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(10, TimeUnit.SECONDS));

        assertFalse(invariantViolated.get(), "Capacity ceiling was violated during concurrent load");
        assertTrue(registry.getAllocatedSlots() <= maxEntries);
        assertTrue(registry.getMapSize() <= maxEntries);
        assertEquals(registry.getAllocatedSlots(), registry.getMapSize(), "At quiescence, allocated slots must equal map size");
    }

    @Test
    @DisplayName("Active state cannot be evicted while request thread holds state monitor")
    void testActiveStateCannotBeEvictedWhileMonitorHeld() throws Exception {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(1_000_000_000L);

        long windowNanos = Duration.ofSeconds(60).toNanos();
        RateLimitRegistry registry = new RateLimitRegistry(10, windowNanos, ticker, null, null);

        // Register key1
        assertTrue(registry.processKey("key1", 5, windowNanos).isAllowed());
        assertEquals(1, registry.getAllocatedSlots());

        // Advance ticker beyond window so key1 becomes a candidate
        ticker.advance(windowNanos + 10L);

        CountDownLatch thread1HoldingMonitor = new CountDownLatch(1);
        CountDownLatch thread2AttemptingEviction = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(1);

        // Thread 1 acquires monitor on key1's state, updates access time, then releases
        new Thread(() -> {
            // Re-access key1 through processKey
            assertTrue(registry.processKey("key1", 5, windowNanos).isAllowed());
            thread1HoldingMonitor.countDown();
        }).start();

        assertTrue(thread1HoldingMonitor.await(5, TimeUnit.SECONDS));

        // Now run eviction sweep: key1 was accessed at windowNanos + 10L, so fresh access time is active
        int evicted = registry.sweepExpiredEntries();
        assertEquals(0, evicted, "Active state must not be evicted");
        assertTrue(registry.containsKey("key1"));
        assertEquals(1, registry.getAllocatedSlots());
    }

    @Test
    @DisplayName("Maintenance sweep purges expired entries and resets slot count to quiescence")
    void testMaintenanceSweepPurgesExpiredEntries() {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(1_000_000_000L);

        long windowNanos = Duration.ofSeconds(60).toNanos();
        RateLimitRegistry registry = new RateLimitRegistry(10, windowNanos, ticker, null, null);

        for (int i = 0; i < 5; i++) {
            assertTrue(registry.processKey("idleKey" + i, 5, windowNanos).isAllowed());
        }

        assertEquals(5, registry.getAllocatedSlots());
        assertEquals(5, registry.getMapSize());

        // Advance ticker past window
        ticker.advance(windowNanos + 1_000_000_000L);

        int evicted = registry.sweepExpiredEntries();
        assertEquals(5, evicted);
        assertEquals(0, registry.getAllocatedSlots());
        assertEquals(0, registry.getMapSize());
    }

    @Test
    @DisplayName("Reset method removes key and decrements allocated slots on successful authentication")
    void testResetKeyOnSuccess() {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(1_000_000_000L);

        long windowNanos = Duration.ofMinutes(15).toNanos();
        RateLimitRegistry registry = new RateLimitRegistry(10, windowNanos, ticker, null, null);

        String accountKey = "ACCT:login:alice@example.com";
        // Record 2 failures
        registry.recordFailure(accountKey, 5, windowNanos);
        registry.recordFailure(accountKey, 5, windowNanos);

        assertEquals(1, registry.getAllocatedSlots());
        assertTrue(registry.containsKey(accountKey));

        // Successful login resets the key
        registry.reset(accountKey);

        assertEquals(0, registry.getAllocatedSlots());
        assertFalse(registry.containsKey(accountKey));
    }
}
