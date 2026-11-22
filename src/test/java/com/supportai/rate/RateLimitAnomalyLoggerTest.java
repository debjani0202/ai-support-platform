package com.supportai.rate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitAnomalyLoggerTest {

    @Test
    @DisplayName("Negative initial ticker value logs first anomaly immediately")
    void testNegativeInitialTickerLogsImmediately() {
        RateLimitAnomalyLogger logger = new RateLimitAnomalyLogger(Duration.ofMinutes(1).toNanos());
        long negativeNow = -50_000_000_000L; // 50s before JVM arbitrary zero

        assertFalse(logger.isInitialized());
        logger.logNegativeElapsed("testComponent", -100L, negativeNow);

        assertTrue(logger.isInitialized(), "First anomaly must initialize logger even when ticker is negative");
        assertEquals(0L, logger.getSuppressedCount(), "Initial log has zero suppressed anomalies");
    }

    @Test
    @DisplayName("Concurrent first anomalies result in exactly one log and correct suppression")
    void testConcurrentFirstAnomalies() throws Exception {
        RateLimitAnomalyLogger logger = new RateLimitAnomalyLogger(Duration.ofMinutes(1).toNanos());
        int threads = 10;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threads);

        for (int i = 0; i < threads; i++) {
            new Thread(() -> {
                try {
                    startLatch.await();
                    logger.logNegativeElapsed("testComponent", -10L, 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            }).start();
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(5, TimeUnit.SECONDS));

        assertTrue(logger.isInitialized());
        // Exactly 1 thread performed the log; remaining 9 threads incremented suppressed count
        assertEquals(9L, logger.getSuppressedCount());
    }

    @Test
    @DisplayName("Cooldown expiration resets suppressed count across Long.MAX_VALUE wraparound")
    void testCooldownExpirationAcrossWraparound() {
        long cooldownNanos = 60_000_000_000L; // 60s
        RateLimitAnomalyLogger logger = new RateLimitAnomalyLogger(cooldownNanos);

        // 1. Initial anomaly 5 seconds before Long.MAX_VALUE
        long t0 = Long.MAX_VALUE - (5L * 1_000_000_000L);
        logger.logNegativeElapsed("testComponent", -10L, t0);
        assertTrue(logger.isInitialized());
        assertEquals(0L, logger.getSuppressedCount());

        // 2. Anomaly 2 seconds later (within cooldown)
        logger.logNegativeElapsed("testComponent", -10L, t0 + (2L * 1_000_000_000L));
        assertEquals(1L, logger.getSuppressedCount());

        // 3. Anomaly 70 seconds later across wraparound (Long.MAX_VALUE -> Long.MIN_VALUE)
        long tExpired = t0 + (70L * 1_000_000_000L);
        logger.logNegativeElapsed("testComponent", -10L, tExpired);

        // Suppressed count reset to 0 after logging
        assertEquals(0L, logger.getSuppressedCount());
    }
}
