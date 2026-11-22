package com.supportai.ai.resilience;

import java.time.Duration;

/**
 * Immutable active state snapshot of the AI circuit breaker.
 */
public record CircuitBreakerSnapshot(
        AiCircuitBreaker.State state,
        int consecutiveFailures,
        long stateGeneration,
        Duration timeInCurrentState,
        boolean probeInFlight
) {
}
