package com.supportai.rate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitStateTest {

    private static class MutableTicker implements NanoTicker {
        private long value;
        public void set(long value) { this.value = value; }
        public void advance(long nanos) { this.value += nanos; }
        @Override public long read() { return this.value; }
    }

    @Test
    @DisplayName("Partially filled ring buffer allows requests and decrements remaining quota")
    void testPartiallyFilledBuffer() {
        long window = Duration.ofSeconds(60).toNanos();
        RateLimitState state = new RateLimitState(3, window);

        RateLimitResult r1 = state.tryAcquire(1000L);
        assertTrue(r1.isAllowed());
        assertEquals(2L, r1.remainingQuota());

        RateLimitResult r2 = state.tryAcquire(2000L);
        assertTrue(r2.isAllowed());
        assertEquals(1L, r2.remainingQuota());

        RateLimitResult r3 = state.tryAcquire(3000L);
        assertTrue(r3.isAllowed());
        assertEquals(0L, r3.remainingQuota());

        assertEquals(3, state.getCount());
        assertEquals(3000L, state.getLastAccessNanos());
    }

    @Test
    @DisplayName("Exact window boundary: rejected at W - 1ns, allowed at W")
    void testExactWindowBoundary() {
        long window = Duration.ofSeconds(60).toNanos(); // 60,000,000,000 ns
        RateLimitState state = new RateLimitState(2, window);

        // Fill buffer with 2 requests at t = 1000 and t = 2000
        assertTrue(state.tryAcquire(1000L).isAllowed());
        assertTrue(state.tryAcquire(2000L).isAllowed());

        // At t = 1000 + window - 1ns: oldest (1000) has NOT expired
        long boundaryMinusOne = 1000L + window - 1L;
        RateLimitResult rejected = state.tryAcquire(boundaryMinusOne);
        assertFalse(rejected.isAllowed());
        assertEquals(1L, rejected.retryAfterSeconds());

        // At t = 1000 + window: oldest (1000) HAS expired (elapsed == window)
        long boundaryExact = 1000L + window;
        RateLimitResult allowed = state.tryAcquire(boundaryExact);
        assertTrue(allowed.isAllowed());
        assertEquals(0L, allowed.remainingQuota());

        // Verify head advanced and oldest timestamp is now 2000
        long[] snapshot = state.getOrderedTimestampsSnapshot();
        assertEquals(2, snapshot.length);
        assertEquals(2000L, snapshot[0]);
        assertEquals(boundaryExact, snapshot[1]);
    }

    @Test
    @DisplayName("Equal timestamps (t_k == t_{k-1}) are preserved in nondecreasing chronological order")
    void testEqualTimestampsPreserved() {
        long window = Duration.ofSeconds(60).toNanos();
        RateLimitState state = new RateLimitState(4, window);

        assertTrue(state.tryAcquire(5000L).isAllowed());
        // Same tick
        assertTrue(state.tryAcquire(5000L).isAllowed());
        assertTrue(state.tryAcquire(6000L).isAllowed());
        // Same tick again
        assertTrue(state.tryAcquire(6000L).isAllowed());

        long[] snapshot = state.getOrderedTimestampsSnapshot();
        assertEquals(4, snapshot.length);
        assertEquals(5000L, snapshot[0]);
        assertEquals(5000L, snapshot[1]);
        assertEquals(6000L, snapshot[2]);
        assertEquals(6000L, snapshot[3]);

        for (int i = 1; i < snapshot.length; i++) {
            assertTrue(snapshot[i] >= snapshot[i - 1], "Nondecreasing invariant violated");
        }
    }

    @Test
    @DisplayName("Chronological ordering invariant holds across Long.MAX_VALUE wraparound")
    void testChronologicalOrderingAcrossWraparound() {
        RateLimitState state = new RateLimitState(4, Duration.ofSeconds(60).toNanos());

        // t0: 5 nanoseconds before Long.MAX_VALUE
        long t0 = Long.MAX_VALUE - 5L;
        assertTrue(state.tryAcquire(t0).isAllowed());

        // t1: exactly Long.MAX_VALUE
        long t1 = Long.MAX_VALUE;
        assertTrue(state.tryAcquire(t1).isAllowed());

        // t2: wraparound to Long.MIN_VALUE (1 nanosecond after Long.MAX_VALUE)
        long t2 = Long.MIN_VALUE;
        assertTrue(state.tryAcquire(t2).isAllowed());

        // t3: Long.MIN_VALUE + 10 nanoseconds
        long t3 = Long.MIN_VALUE + 10L;
        assertTrue(state.tryAcquire(t3).isAllowed());

        long[] ordered = state.getOrderedTimestampsSnapshot();
        assertEquals(4, ordered.length);

        for (int i = 1; i < ordered.length; i++) {
            long delta = ordered[i] - ordered[i - 1];
            assertTrue(delta >= 0, "Wrap-safe delta must be non-negative: " + delta);
        }

        assertEquals(5L, ordered[1] - ordered[0]);
        assertEquals(1L, ordered[2] - ordered[1]);
        assertEquals(10L, ordered[3] - ordered[2]);
    }

    @Test
    @DisplayName("Sliding window correctly rejects within window across wraparound")
    void testRejectionAcrossWraparound() {
        long window = Duration.ofSeconds(60).toNanos();
        RateLimitState state = new RateLimitState(2, window);

        long t0 = Long.MAX_VALUE - (10L * 1_000_000_000L); // 10s before wrap
        assertTrue(state.tryAcquire(t0).isAllowed());

        long t1 = Long.MAX_VALUE;
        assertTrue(state.tryAcquire(t1).isAllowed());

        // Arrive 20s after wrap (30s elapsed from t0, window is 60s)
        long t2 = Long.MIN_VALUE + (20L * 1_000_000_000L) - 1L;
        RateLimitResult rejection = state.tryAcquire(t2);

        assertFalse(rejection.isAllowed());
        assertEquals(30L, rejection.retryAfterSeconds());
    }

    @Test
    @DisplayName("Oldest request expiration and new request allowance across wraparound")
    void testExpirationAcrossWraparound() {
        long window = Duration.ofSeconds(60).toNanos();
        RateLimitState state = new RateLimitState(2, window);

        long t0 = Long.MAX_VALUE - (5L * 1_000_000_000L);
        assertTrue(state.tryAcquire(t0).isAllowed());

        long t1 = Long.MAX_VALUE;
        assertTrue(state.tryAcquire(t1).isAllowed());

        // Elapsed = 60s + 1ns from t0
        long t2 = t0 + (60L * 1_000_000_000L + 1L);
        RateLimitResult allowed = state.tryAcquire(t2);

        assertTrue(allowed.isAllowed());
        assertEquals(0L, allowed.remainingQuota());
    }

    @Test
    @DisplayName("Negative elapsed time triggers anomaly logger, resets ring buffer, and allows request")
    void testNegativeElapsedTimeSelfHealing() {
        RateLimitAnomalyLogger anomalyLogger = new RateLimitAnomalyLogger();
        long window = Duration.ofSeconds(60).toNanos();
        RateLimitState state = new RateLimitState(2, window, anomalyLogger);

        assertTrue(state.tryAcquire(10_000_000_000L).isAllowed());
        assertTrue(state.tryAcquire(11_000_000_000L).isAllowed());
        assertEquals(2, state.getCount());

        // Artificial backwards clock jump: now = 5_000_000_000L (oldest was 10_000_000_000L)
        // elapsed = 5B - 10B = -5B < 0
        RateLimitResult recoveryResult = state.tryAcquire(5_000_000_000L);

        assertTrue(recoveryResult.isAllowed());
        assertEquals(1, state.getCount());
        assertEquals(5_000_000_000L, state.getLastAccessNanos());
        assertTrue(anomalyLogger.isInitialized(), "Anomaly logger must be initialized");
    }

    @Test
    @DisplayName("Retry-After integer quotient/remainder calculation meets exact requirements")
    void testRetryAfterCalculations() {
        // Exactly 1 second remaining: 1,000,000,000 ns -> 1s
        assertEquals(1L, RateLimitState.calculateRetryAfter(1_000_000_000L));

        // Fractional second remaining: 450,000,000 ns -> 1s
        assertEquals(1L, RateLimitState.calculateRetryAfter(450_000_000L));

        // Exactly 2 seconds remaining: 2,000,000,000 ns -> 2s
        assertEquals(2L, RateLimitState.calculateRetryAfter(2_000_000_000L));

        // One nanosecond more than one second: 1,000,000,001 ns -> 2s
        assertEquals(2L, RateLimitState.calculateRetryAfter(1_000_000_001L));

        // 0 or negative remaining -> minimum 1s enforced
        assertEquals(1L, RateLimitState.calculateRetryAfter(0L));
        assertEquals(1L, RateLimitState.calculateRetryAfter(-500L));
    }
}
