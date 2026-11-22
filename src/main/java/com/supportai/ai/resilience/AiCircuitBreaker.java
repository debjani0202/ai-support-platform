package com.supportai.ai.resilience;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;

/**
 * Thread-safe, synchronized circuit breaker for local Ollama LLM requests.
 * Uses monotonic state generations to guarantee that stale in-flight requests
 * can never corrupt newer circuit breaker states.
 */
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "ollama", matchIfMissing = true)
public class AiCircuitBreaker {

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private static final Logger log = LoggerFactory.getLogger(AiCircuitBreaker.class);

    private final int failureThreshold;
    private final Duration openDuration;
    private final Clock clock;

    private State state = State.CLOSED;
    private int consecutiveFailures = 0;
    private long lastStateChangeEpochMs;
    private long stateGeneration = 0;
    private long currentProbeId = 0;
    private boolean halfOpenProbeInFlight = false;

    @Autowired
    public AiCircuitBreaker(
            @Value("${app.ai.circuit-breaker.failure-threshold:3}") int failureThreshold,
            @Value("${app.ai.circuit-breaker.open-duration-ms:30000}") long openDurationMs
    ) {
        this(failureThreshold, Duration.ofMillis(openDurationMs), Clock.systemUTC());
    }

    public AiCircuitBreaker(int failureThreshold, Duration openDuration, Clock clock) {
        if (failureThreshold <= 0) {
            throw new IllegalArgumentException("Failure threshold must be positive, got: " + failureThreshold);
        }
        if (openDuration == null || openDuration.isNegative() || openDuration.isZero()) {
            throw new IllegalArgumentException("Open duration must be positive");
        }
        if (clock == null) {
            throw new IllegalArgumentException("Clock must not be null");
        }
        this.failureThreshold = failureThreshold;
        this.openDuration = openDuration;
        this.clock = clock;
        this.lastStateChangeEpochMs = clock.millis();
    }

    /**
     * Atomically evaluates whether a call is permitted and returns an owned execution token.
     *
     * @return an active CircuitBreakerToken if permitted; null if rejected (circuit OPEN or probe already running)
     */
    public synchronized CircuitBreakerToken tryAcquirePermission() {
        refreshState();

        if (state == State.CLOSED) {
            return new CircuitBreakerToken(this, stateGeneration, false, 0);
        }

        if (state == State.HALF_OPEN) {
            if (!halfOpenProbeInFlight) {
                halfOpenProbeInFlight = true;
                currentProbeId++;
                long assignedProbeId = currentProbeId;
                log.info("AI Circuit Breaker: granted trial probe token #{} in HALF_OPEN (generation {})",
                        assignedProbeId, stateGeneration);
                return new CircuitBreakerToken(this, stateGeneration, true, assignedProbeId);
            }
            return null; // Probe already in flight
        }

        // State is OPEN and openDuration has not elapsed
        return null;
    }

    /**
     * Releases probe ownership if a request terminates before HTTP dispatch.
     * Strictly verifies that only the designated owner of the active probe can release it.
     */
    synchronized void releasePermission(CircuitBreakerToken token) {
        if (!token.isProbe()) {
            return; // Normal closed-state requests have no probe slot to release
        }

        // 1. Generation check: Must match active state generation
        if (token.getGeneration() != stateGeneration) {
            log.debug("AI Circuit Breaker: ignored release from stale probe token #{} (token generation {}, current {})",
                    token.getProbeId(), token.getGeneration(), stateGeneration);
            return;
        }

        // 2. Ownership Verification:
        // Must be in HALF_OPEN, probe must be in flight, and probeId must match currentProbeId.
        if (state == State.HALF_OPEN && halfOpenProbeInFlight && token.getProbeId() == currentProbeId) {
            halfOpenProbeInFlight = false;
            log.debug("AI Circuit Breaker: probe token #{} safely released; probe slot reopened", token.getProbeId());
        }
    }

    /**
     * Records a verified successful call to Ollama.
     */
    synchronized void recordSuccess(CircuitBreakerToken token) {
        // Stale token check: If state transitioned while this request was in flight, ignore!
        if (token.getGeneration() != stateGeneration) {
            log.debug("AI Circuit Breaker: ignored success from stale token (token generation {}, current {})",
                    token.getGeneration(), stateGeneration);
            return;
        }

        if (token.isProbe()) {
            // Only the designated probe owner can close the circuit
            if (state == State.HALF_OPEN && token.getProbeId() == currentProbeId) {
                state = State.CLOSED;
                stateGeneration++; // Monotonic state progression
                consecutiveFailures = 0;
                lastStateChangeEpochMs = clock.millis();
                halfOpenProbeInFlight = false;
                log.info("AI Circuit Breaker probe #{} succeeded: transitioned to CLOSED (generation {})",
                        token.getProbeId(), stateGeneration);
            }
        } else {
            // Closed-state success resets failure counter
            if (state == State.CLOSED) {
                consecutiveFailures = 0;
            }
        }
    }

    /**
     * Records an upstream Ollama infrastructure failure.
     */
    synchronized void recordFailure(CircuitBreakerToken token) {
        // Stale token check: If state transitioned while this request was in flight, ignore!
        if (token.getGeneration() != stateGeneration) {
            log.debug("AI Circuit Breaker: ignored failure from stale token (token generation {}, current {})",
                    token.getGeneration(), stateGeneration);
            return;
        }

        if (token.isProbe()) {
            // Only the designated probe owner can trip the circuit back to OPEN
            if (state == State.HALF_OPEN && token.getProbeId() == currentProbeId) {
                state = State.OPEN;
                stateGeneration++; // Monotonic state progression
                lastStateChangeEpochMs = clock.millis();
                halfOpenProbeInFlight = false;
                log.warn("AI Circuit Breaker probe #{} failed: transitioned from HALF_OPEN to OPEN (generation {})",
                        token.getProbeId(), stateGeneration);
            }
            return;
        }

        if (state == State.CLOSED) {
            consecutiveFailures++;
            if (consecutiveFailures >= failureThreshold) {
                state = State.OPEN;
                stateGeneration++; // Monotonic state progression
                lastStateChangeEpochMs = clock.millis();
                log.warn("AI Circuit Breaker tripped from CLOSED to OPEN after {} consecutive failures (generation {})",
                        consecutiveFailures, stateGeneration);
            }
        }
    }

    /**
     * Authoritative, thread-safe state check with automatic cooldown progression.
     */
    public synchronized State getState() {
        refreshState();
        return state;
    }

    public synchronized int getConsecutiveFailures() {
        return consecutiveFailures;
    }

    public synchronized long getStateGeneration() {
        return stateGeneration;
    }

    public synchronized boolean isHalfOpenProbeInFlight() {
        return halfOpenProbeInFlight;
    }

    public int getFailureThreshold() {
        return failureThreshold;
    }

    public Duration getOpenDuration() {
        return openDuration;
    }

    /**
     * Active state snapshot of circuit status.
     * Invokes refreshState() so callers get current active state.
     */
    public synchronized CircuitBreakerSnapshot getSnapshot() {
        refreshState();
        long elapsedMs = Math.max(0, clock.millis() - lastStateChangeEpochMs);
        return new CircuitBreakerSnapshot(
                state,
                consecutiveFailures,
                stateGeneration,
                Duration.ofMillis(elapsedMs),
                halfOpenProbeInFlight
        );
    }

    /**
     * Purely observational, non-mutating snapshot method for health checks and monitoring.
     *
     * Guarantees:
     * - Does NOT call refreshState().
     * - Does NOT mutate state.
     * - Does NOT increment stateGeneration.
     * - Does NOT alter lastStateChangeEpochMs.
     * - Does NOT interfere with or allocate an active HALF_OPEN probe.
     */
    public synchronized PassiveHealthSnapshot getPassiveSnapshot() {
        long elapsedMs = Math.max(0, clock.millis() - lastStateChangeEpochMs);
        State effective = state;
        boolean cooldownElapsed = false;

        if (state == State.OPEN) {
            if (elapsedMs >= openDuration.toMillis()) {
                // Cooldown has elapsed: effectively ready to probe, but state is NOT mutated in memory.
                effective = State.HALF_OPEN;
                cooldownElapsed = true;
            }
        }

        return new PassiveHealthSnapshot(
                state,
                effective,
                cooldownElapsed,
                consecutiveFailures,
                stateGeneration,
                Duration.ofMillis(elapsedMs),
                halfOpenProbeInFlight
        );
    }

    private void refreshState() {
        if (state == State.OPEN) {
            long now = clock.millis();
            if (now - lastStateChangeEpochMs >= openDuration.toMillis()) {
                state = State.HALF_OPEN;
                stateGeneration++; // Monotonic increment when transitioning to HALF_OPEN
                lastStateChangeEpochMs = now;
                halfOpenProbeInFlight = false;
                log.info("AI Circuit Breaker open duration elapsed: transitioned from OPEN to HALF_OPEN (generation {})",
                        stateGeneration);
            }
        }
    }
}
