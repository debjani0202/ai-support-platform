package com.supportai.ai.resilience;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiCircuitBreakerTest {

    private MutableTestClock testClock;
    private AiCircuitBreaker circuitBreaker;

    @BeforeEach
    void setUp() {
        testClock = new MutableTestClock(Instant.parse("2026-01-01T00:00:00Z"));
        circuitBreaker = new AiCircuitBreaker(3, Duration.ofSeconds(30), testClock);
    }

    @Test
    @DisplayName("Rejects invalid constructor parameters")
    void rejectsInvalidConstructorParameters() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new AiCircuitBreaker(0, Duration.ofSeconds(30), testClock)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new AiCircuitBreaker(-1, Duration.ofSeconds(30), testClock)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new AiCircuitBreaker(3, null, testClock)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new AiCircuitBreaker(3, Duration.ZERO, testClock)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new AiCircuitBreaker(3, Duration.ofSeconds(-5), testClock)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new AiCircuitBreaker(3, Duration.ofSeconds(30), null)
        );
    }

    @Test
    @DisplayName("Initializes in CLOSED state with zero failures and generation zero")
    void initializesInClosedState() {
        assertEquals(AiCircuitBreaker.State.CLOSED, circuitBreaker.getState());
        assertEquals(0, circuitBreaker.getConsecutiveFailures());
        assertEquals(0L, circuitBreaker.getStateGeneration());
        assertFalse(circuitBreaker.isHalfOpenProbeInFlight());
        assertEquals(3, circuitBreaker.getFailureThreshold());
        assertEquals(Duration.ofSeconds(30), circuitBreaker.getOpenDuration());

        CircuitBreakerToken token = circuitBreaker.tryAcquirePermission();
        assertNotNull(token);
        assertFalse(token.isProbe());
        assertEquals(0L, token.getGeneration());
        assertEquals(0L, token.getProbeId());
        assertFalse(token.isCompleted());
    }

    @Test
    @DisplayName("Failures below threshold increment failure counter without changing CLOSED state")
    void failuresBelowThresholdIncrementCounter() {
        CircuitBreakerToken token1 = circuitBreaker.tryAcquirePermission();
        token1.recordFailure();

        assertEquals(1, circuitBreaker.getConsecutiveFailures());
        assertEquals(AiCircuitBreaker.State.CLOSED, circuitBreaker.getState());
        assertEquals(0L, circuitBreaker.getStateGeneration());

        CircuitBreakerToken token2 = circuitBreaker.tryAcquirePermission();
        token2.recordFailure();

        assertEquals(2, circuitBreaker.getConsecutiveFailures());
        assertEquals(AiCircuitBreaker.State.CLOSED, circuitBreaker.getState());
        assertEquals(0L, circuitBreaker.getStateGeneration());
    }

    @Test
    @DisplayName("Successful execution resets consecutive failure counter to zero")
    void successResetsConsecutiveFailures() {
        circuitBreaker.tryAcquirePermission().recordFailure();
        circuitBreaker.tryAcquirePermission().recordFailure();
        assertEquals(2, circuitBreaker.getConsecutiveFailures());

        CircuitBreakerToken successToken = circuitBreaker.tryAcquirePermission();
        successToken.recordSuccess();

        assertEquals(0, circuitBreaker.getConsecutiveFailures());
        assertEquals(AiCircuitBreaker.State.CLOSED, circuitBreaker.getState());
        assertEquals(0L, circuitBreaker.getStateGeneration());
    }

    @Test
    @DisplayName("Reaching failure threshold trips circuit breaker to OPEN at generation one")
    void reachingFailureThresholdTripsToOpen() {
        circuitBreaker.tryAcquirePermission().recordFailure();
        circuitBreaker.tryAcquirePermission().recordFailure();
        circuitBreaker.tryAcquirePermission().recordFailure();

        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());
        assertEquals(3, circuitBreaker.getConsecutiveFailures());
        assertEquals(1L, circuitBreaker.getStateGeneration());
        assertNull(circuitBreaker.tryAcquirePermission(), "Requests must fail fast in OPEN state");
    }

    @Test
    @DisplayName("In OPEN state before openDuration elapses, requests are rejected and state remains OPEN")
    void openStateRejectsCallsBeforeCooldownElapses() {
        tripCircuitToOpen();

        testClock.advance(Duration.ofSeconds(15));
        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());
        assertNull(circuitBreaker.tryAcquirePermission());

        testClock.advance(Duration.ofSeconds(14)); // 29s total, openDuration=30s
        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());
        assertNull(circuitBreaker.tryAcquirePermission());
    }

    @Test
    @DisplayName("After openDuration elapses, tryAcquirePermission transitions to HALF_OPEN at generation two and grants single probe")
    void openStateTransitionsToHalfOpenAfterCooldown() {
        tripCircuitToOpen(); // generation 1

        testClock.advance(Duration.ofSeconds(31)); // 31s elapsed

        CircuitBreakerToken probeToken = circuitBreaker.tryAcquirePermission();
        assertNotNull(probeToken, "Should grant single probe in HALF_OPEN");
        assertTrue(probeToken.isProbe());
        assertEquals(1L, probeToken.getProbeId());
        assertEquals(2L, probeToken.getGeneration());

        assertEquals(AiCircuitBreaker.State.HALF_OPEN, circuitBreaker.getState());
        assertEquals(2L, circuitBreaker.getStateGeneration());
        assertTrue(circuitBreaker.isHalfOpenProbeInFlight());

        // Concurrent caller must be rejected because probe is already in flight
        assertNull(circuitBreaker.tryAcquirePermission(), "Only one probe in flight allowed");
    }

    @Test
    @DisplayName("Successful HALF_OPEN probe transitions circuit to CLOSED at generation three")
    void halfOpenProbeSuccessClosesCircuit() {
        tripCircuitToOpen(); // generation 1
        testClock.advance(Duration.ofSeconds(31));

        CircuitBreakerToken probeToken = circuitBreaker.tryAcquirePermission(); // generation 2, probeId 1
        probeToken.recordSuccess();

        assertEquals(AiCircuitBreaker.State.CLOSED, circuitBreaker.getState());
        assertEquals(3L, circuitBreaker.getStateGeneration());
        assertEquals(0, circuitBreaker.getConsecutiveFailures());
        assertFalse(circuitBreaker.isHalfOpenProbeInFlight());

        // Subsequent requests are permitted normally in CLOSED
        CircuitBreakerToken newToken = circuitBreaker.tryAcquirePermission();
        assertNotNull(newToken);
        assertFalse(newToken.isProbe());
        assertEquals(3L, newToken.getGeneration());
    }

    @Test
    @DisplayName("Failed HALF_OPEN probe transitions circuit back to OPEN at generation three")
    void halfOpenProbeFailureTripsBackToOpen() {
        tripCircuitToOpen(); // generation 1
        testClock.advance(Duration.ofSeconds(31));

        CircuitBreakerToken probeToken = circuitBreaker.tryAcquirePermission(); // generation 2, probeId 1
        probeToken.recordFailure();

        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());
        assertEquals(3L, circuitBreaker.getStateGeneration());
        assertFalse(circuitBreaker.isHalfOpenProbeInFlight());

        // Immediately rejected because circuit is back in OPEN
        assertNull(circuitBreaker.tryAcquirePermission());
    }

    @Test
    @DisplayName("Releasing HALF_OPEN probe before dispatch reopens probe slot at same generation")
    void halfOpenProbeReleaseBeforeDispatchReopensSlot() {
        tripCircuitToOpen(); // generation 1
        testClock.advance(Duration.ofSeconds(31));

        CircuitBreakerToken probeToken1 = circuitBreaker.tryAcquirePermission(); // generation 2, probeId 1
        assertTrue(circuitBreaker.isHalfOpenProbeInFlight());

        // Probe cancelled before HTTP dispatch (e.g. semaphore rejected or thread interrupted)
        probeToken1.release();

        assertEquals(AiCircuitBreaker.State.HALF_OPEN, circuitBreaker.getState());
        assertEquals(2L, circuitBreaker.getStateGeneration(), "Generation must not change on pre-dispatch release");
        assertFalse(circuitBreaker.isHalfOpenProbeInFlight(), "Probe slot must be reopened");

        // Next incoming request can acquire the reopened probe slot
        CircuitBreakerToken probeToken2 = circuitBreaker.tryAcquirePermission();
        assertNotNull(probeToken2);
        assertTrue(probeToken2.isProbe());
        assertEquals(2L, probeToken2.getProbeId(), "Probe ID increments for new attempt");
        assertEquals(2L, probeToken2.getGeneration());
        assertTrue(circuitBreaker.isHalfOpenProbeInFlight());
    }

    @Test
    @DisplayName("Stale probe release does not reopen an active probe slot")
    void staleProbeReleaseIsIgnored() {
        tripCircuitToOpen(); // generation 1
        testClock.advance(Duration.ofSeconds(31));

        CircuitBreakerToken probeToken1 = circuitBreaker.tryAcquirePermission(); // gen 2, probeId 1
        probeToken1.recordFailure(); // trips back to OPEN, generation 3

        testClock.advance(Duration.ofSeconds(31));
        CircuitBreakerToken probeToken2 = circuitBreaker.tryAcquirePermission(); // gen 4, probeId 2
        assertTrue(circuitBreaker.isHalfOpenProbeInFlight());

        // Delayed/stale thread attempts to release probeToken1
        probeToken1.release();

        // Must be ignored: probeToken2 is still in flight!
        assertTrue(circuitBreaker.isHalfOpenProbeInFlight());
        assertEquals(4L, circuitBreaker.getStateGeneration());
    }

    @Test
    @DisplayName("Stale CLOSED token cannot reset failure counter after circuit has opened")
    void staleClosedTokenCannotResetFailuresAfterCircuitOpened() {
        // Generation 0: Request A starts
        CircuitBreakerToken tokenA = circuitBreaker.tryAcquirePermission();
        assertEquals(0L, tokenA.getGeneration());

        // 3 consecutive failures trip circuit to OPEN at generation 1
        tripCircuitToOpen();
        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());
        assertEquals(1L, circuitBreaker.getStateGeneration());
        assertEquals(3, circuitBreaker.getConsecutiveFailures());

        // Delayed tokenA finishes and reports success
        tokenA.recordSuccess();

        // Stale success must be ignored
        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());
        assertEquals(1L, circuitBreaker.getStateGeneration());
        assertEquals(3, circuitBreaker.getConsecutiveFailures());
    }

    @Test
    @DisplayName("Stale CLOSED token cannot trip newer HALF_OPEN state")
    void staleClosedTokenCannotTripNewerHalfOpenState() {
        CircuitBreakerToken tokenA = circuitBreaker.tryAcquirePermission(); // generation 0

        tripCircuitToOpen(); // generation 1
        testClock.advance(Duration.ofSeconds(31));
        CircuitBreakerToken probeToken = circuitBreaker.tryAcquirePermission(); // generation 2
        assertEquals(AiCircuitBreaker.State.HALF_OPEN, circuitBreaker.getState());
        assertEquals(2L, circuitBreaker.getStateGeneration());

        // Stale tokenA reports failure
        tokenA.recordFailure();

        // Must be ignored: state remains HALF_OPEN at generation 2
        assertEquals(AiCircuitBreaker.State.HALF_OPEN, circuitBreaker.getState());
        assertEquals(2L, circuitBreaker.getStateGeneration());
        assertTrue(circuitBreaker.isHalfOpenProbeInFlight());
    }

    @Test
    @DisplayName("Token completion is atomic and idempotent")
    void tokenCompletionIsAtomicAndIdempotent() {
        CircuitBreakerToken token = circuitBreaker.tryAcquirePermission();
        assertFalse(token.isCompleted());

        token.recordFailure();
        assertTrue(token.isCompleted());
        assertEquals(1, circuitBreaker.getConsecutiveFailures());

        // Second failure call on same token must be ignored
        token.recordFailure();
        assertEquals(1, circuitBreaker.getConsecutiveFailures());

        // Success call on already failed token must be ignored
        token.recordSuccess();
        assertEquals(1, circuitBreaker.getConsecutiveFailures());
    }

    @Test
    @DisplayName("Concurrent recordSuccess and recordFailure on same token produces exactly one outcome")
    void concurrentSuccessAndFailureProducesExactlyOneOutcome() throws InterruptedException {
        CircuitBreakerToken token = circuitBreaker.tryAcquirePermission();
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(2);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    token.recordSuccess();
                } catch (InterruptedException ignored) {
                } finally {
                    doneLatch.countDown();
                }
            });

            executor.submit(() -> {
                try {
                    startLatch.await();
                    token.recordFailure();
                } catch (InterruptedException ignored) {
                } finally {
                    doneLatch.countDown();
                }
            });

            startLatch.countDown();
            assertTrue(doneLatch.await(5, TimeUnit.SECONDS));

            assertTrue(token.isCompleted());
            // Either success won (failures == 0) or failure won (failures == 1), but never corrupted
            int failures = circuitBreaker.getConsecutiveFailures();
            assertTrue(failures == 0 || failures == 1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("PassiveHealthSnapshot is purely observational and never mutates circuit state or generation")
    void passiveHealthSnapshotNeverMutatesCircuitBreaker() {
        tripCircuitToOpen(); // generation 1
        assertEquals(1L, circuitBreaker.getStateGeneration());

        testClock.advance(Duration.ofSeconds(31)); // cooldown elapsed

        // Execute passive snapshot repeatedly
        for (int i = 0; i < 50; i++) {
            PassiveHealthSnapshot snapshot = circuitBreaker.getPassiveSnapshot();
            assertEquals(AiCircuitBreaker.State.OPEN, snapshot.actualState());
            assertEquals(AiCircuitBreaker.State.HALF_OPEN, snapshot.effectiveState());
            assertTrue(snapshot.cooldownElapsed());
            assertEquals(1L, snapshot.stateGeneration(), "Passive snapshot must NEVER increment generation");
            assertFalse(snapshot.probeInFlight());
            assertEquals(3, snapshot.consecutiveFailures());
        }

        // Internal memory state was completely unmutated
        assertEquals(1L, circuitBreaker.getStateGeneration());
        assertFalse(circuitBreaker.isHalfOpenProbeInFlight());

        // Active acquisition actively mutates to HALF_OPEN (generation 2)
        CircuitBreakerToken probeToken = circuitBreaker.tryAcquirePermission();
        assertNotNull(probeToken);
        assertEquals(2L, circuitBreaker.getStateGeneration());
        assertEquals(AiCircuitBreaker.State.HALF_OPEN, circuitBreaker.getState());
    }

    @Test
    @DisplayName("Active snapshot reflects refreshed state")
    void activeSnapshotReflectsRefreshedState() {
        tripCircuitToOpen();
        testClock.advance(Duration.ofSeconds(31));

        CircuitBreakerSnapshot snapshot = circuitBreaker.getSnapshot();
        assertEquals(AiCircuitBreaker.State.HALF_OPEN, snapshot.state());
        assertEquals(2L, snapshot.stateGeneration());
    }

    @Test
    @DisplayName("High concurrency stress test maintains thread-safety and state machine integrity")
    void highConcurrencyStressTestMaintainsIntegrity() throws InterruptedException {
        int threadCount = 20;
        int operationsPerThread = 100;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        AtomicInteger totalGranted = new AtomicInteger(0);

        try {
            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        for (int op = 0; op < operationsPerThread; op++) {
                            CircuitBreakerToken token = circuitBreaker.tryAcquirePermission();
                            if (token != null) {
                                totalGranted.incrementAndGet();
                                if (op % 3 == 0) {
                                    token.recordFailure();
                                } else {
                                    token.recordSuccess();
                                }
                            }
                            // Read passive snapshot concurrently
                            PassiveHealthSnapshot snapshot = circuitBreaker.getPassiveSnapshot();
                            assertNotNull(snapshot);
                        }
                    } catch (InterruptedException ignored) {
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            assertTrue(doneLatch.await(10, TimeUnit.SECONDS));

            assertTrue(totalGranted.get() > 0);
            assertNotNull(circuitBreaker.getState());
            assertTrue(circuitBreaker.getConsecutiveFailures() >= 0);
            assertTrue(circuitBreaker.getConsecutiveFailures() <= circuitBreaker.getFailureThreshold());
        } finally {
            executor.shutdownNow();
        }
    }

    private void tripCircuitToOpen() {
        for (int i = 0; i < 3; i++) {
            CircuitBreakerToken token = circuitBreaker.tryAcquirePermission();
            assertNotNull(token);
            token.recordFailure();
        }
    }

    private static class MutableTestClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableTestClock(Instant startInstant) {
            this.instant = startInstant;
            this.zone = ZoneOffset.UTC;
        }

        void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
