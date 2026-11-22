package com.supportai.rate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class AtomicGlobalFallbackLimiterTest {

    private static class ControllableTicker implements NanoTicker {
        private long value;
        public void set(long val) { this.value = val; }
        public void advance(long delta) { this.value += delta; }
        @Override public long read() { return this.value; }
    }

    @Test
    @DisplayName("Allows requests up to ceiling limit and rejects subsequent requests with Retry-After")
    void testCeilingLimitEnforced() {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(1_000_000_000L);

        Duration window = Duration.ofSeconds(60);
        AtomicGlobalFallbackLimiter fallback = new AtomicGlobalFallbackLimiter(3, window, ticker);

        RateLimitResult r1 = fallback.tryAcquire();
        assertTrue(r1.isAllowed());
        assertEquals(2L, r1.remainingQuota());

        RateLimitResult r2 = fallback.tryAcquire();
        assertTrue(r2.isAllowed());
        assertEquals(1L, r2.remainingQuota());

        RateLimitResult r3 = fallback.tryAcquire();
        assertTrue(r3.isAllowed());
        assertEquals(0L, r3.remainingQuota());

        // 4th request exceeds ceiling
        RateLimitResult r4 = fallback.tryAcquire();
        assertFalse(r4.isAllowed());
        assertTrue(r4.retryAfterSeconds() > 0);
        assertEquals(60L, r4.retryAfterSeconds());
    }

    @Test
    @DisplayName("Epoch advances cleanly across Long.MAX_VALUE wraparound")
    void testEpochAdvancementAcrossWraparound() {
        ControllableTicker ticker = new ControllableTicker();
        // Origin 5 seconds before Long.MAX_VALUE
        ticker.set(Long.MAX_VALUE - (5L * 1_000_000_000L));

        Duration window = Duration.ofSeconds(60);
        AtomicGlobalFallbackLimiter fallback = new AtomicGlobalFallbackLimiter(2, window, ticker);

        // Epoch 0 (t = 0 elapsed)
        assertTrue(fallback.tryAcquire().isAllowed());
        assertEquals(0L, fallback.getCurrentEpoch());

        // Advance 10s: crosses Long.MAX_VALUE into negative numbers
        // Elapsed = 10s -> still Epoch 0
        ticker.advance(10L * 1_000_000_000L);
        assertTrue(fallback.tryAcquire().isAllowed());
        assertEquals(0L, fallback.getCurrentEpoch());

        // Advance 55s: total elapsed = 65s -> Epoch 1
        ticker.advance(55L * 1_000_000_000L);
        RateLimitResult epoch1Result = fallback.tryAcquire();
        assertTrue(epoch1Result.isAllowed());
        assertEquals(1L, fallback.getCurrentEpoch());
        assertEquals(1, fallback.getCurrentCount());
    }

    @Test
    @DisplayName("Thread A detects stale sampled epoch across wraparound boundary, retries, and succeeds")
    void testStaleEpochRetryAcrossBoundaryDeterministically() throws Exception {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(Long.MAX_VALUE - 1_000_000_000L); // 1s before wrap

        Duration window = Duration.ofSeconds(60);
        CountDownLatch threadASampledEpoch0 = new CountDownLatch(1);
        CountDownLatch threadBAdvancedToEpoch1 = new CountDownLatch(1);
        AtomicInteger threadARetryIterations = new AtomicInteger(0);

        AtomicReference<Thread> threadARef = new AtomicReference<>();

        Consumer<Long> hook = epoch -> {
            // Strictly bind to Thread A
            if (Thread.currentThread() != threadARef.get()) {
                return;
            }

            if (epoch == 0L) {
                threadASampledEpoch0.countDown();
                try {
                    threadBAdvancedToEpoch1.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } else {
                threadARetryIterations.incrementAndGet();
            }
        };

        AtomicGlobalFallbackLimiter fallback =
                new AtomicGlobalFallbackLimiter(5, window, ticker, hook);

        // Advance ticker to 59.9s into Epoch 0
        ticker.advance(59L * 1_000_000_000L + 900_000_000L);

        AtomicReference<RateLimitResult> threadAResult = new AtomicReference<>();
        Thread threadA = new Thread(() -> threadAResult.set(fallback.tryAcquire()), "Thread-A-StaleTest");
        threadARef.set(threadA);
        threadA.start();

        // 1. Thread A samples Epoch 0 and pauses
        assertTrue(threadASampledEpoch0.await(5, TimeUnit.SECONDS));

        // 2. Advance ticker across wraparound (Long.MAX_VALUE -> Long.MIN_VALUE) to 60.1s (Epoch 1)
        ticker.advance(200_000_000L);

        // 3. Thread B executes tryAcquire() in Epoch 1
        RateLimitResult threadBResult = fallback.tryAcquire();
        assertTrue(threadBResult.isAllowed());
        assertEquals(1L, fallback.getCurrentEpoch());
        assertEquals(1, fallback.getCurrentCount());

        // 4. Release Thread A
        threadBAdvancedToEpoch1.countDown();
        threadA.join(5000);

        // 5. Verification: Thread A retried in Epoch 1 and succeeded
        assertNotNull(threadAResult.get());
        assertTrue(threadAResult.get().isAllowed());
        assertEquals(1, threadARetryIterations.get(), "Thread A must execute retry loop exactly once");
        assertEquals(2, fallback.getCurrentCount(), "Total requests in Epoch 1 must be 2");
    }

    @Test
    @DisplayName("Documented fixed-window boundary burst allows ceiling in adjacent windows")
    void testBoundaryBurstDocumentation() {
        ControllableTicker ticker = new ControllableTicker();
        ticker.set(0L);

        Duration window = Duration.ofSeconds(60);
        int ceiling = 3;
        AtomicGlobalFallbackLimiter fallback = new AtomicGlobalFallbackLimiter(ceiling, window, ticker);

        // Advance to 59.9s in Epoch 0
        ticker.advance(59L * 1_000_000_000L + 900_000_000L);
        assertTrue(fallback.tryAcquire().isAllowed());
        assertTrue(fallback.tryAcquire().isAllowed());
        assertTrue(fallback.tryAcquire().isAllowed());
        assertFalse(fallback.tryAcquire().isAllowed()); // 4th rejected in Epoch 0

        // Advance 0.2s to 60.1s (Epoch 1)
        ticker.advance(200_000_000L);
        assertTrue(fallback.tryAcquire().isAllowed());
        assertTrue(fallback.tryAcquire().isAllowed());
        assertTrue(fallback.tryAcquire().isAllowed());
        assertFalse(fallback.tryAcquire().isAllowed()); // 4th rejected in Epoch 1
    }
}
