package com.supportai.ai.resilience;

import java.time.Duration;

/**
 * Immutable observational snapshot for health checks and monitoring.
 * Exposes both the actual state in memory and the effective state without mutating the circuit breaker.
 */
public record PassiveHealthSnapshot(
        AiCircuitBreaker.State actualState,
        AiCircuitBreaker.State effectiveState,
        boolean cooldownElapsed,
        int consecutiveFailures,
        long stateGeneration,
        Duration timeInCurrentState,
        boolean probeInFlight
) {
}
