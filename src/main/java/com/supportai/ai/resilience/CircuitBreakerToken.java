package com.supportai.ai.resilience;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handle representing an acquired circuit breaker execution permit.
 * Thread-safe and atomic; guarantees exactly one terminal outcome per token.
 */
public class CircuitBreakerToken implements AutoCloseable {

    private final AiCircuitBreaker circuitBreaker;
    private final long generation;
    private final boolean isProbe;
    private final long probeId;
    private final AtomicBoolean completed = new AtomicBoolean(false);

    CircuitBreakerToken(AiCircuitBreaker circuitBreaker, long generation, boolean isProbe, long probeId) {
        this.circuitBreaker = circuitBreaker;
        this.generation = generation;
        this.isProbe = isProbe;
        this.probeId = probeId;
    }

    public long getGeneration() {
        return generation;
    }

    public boolean isProbe() {
        return isProbe;
    }

    public long getProbeId() {
        return probeId;
    }

    public boolean isCompleted() {
        return completed.get();
    }

    public void recordSuccess() {
        if (completed.compareAndSet(false, true)) {
            circuitBreaker.recordSuccess(this);
        }
    }

    public void recordFailure() {
        if (completed.compareAndSet(false, true)) {
            circuitBreaker.recordFailure(this);
        }
    }

    public void release() {
        if (completed.compareAndSet(false, true)) {
            circuitBreaker.releasePermission(this);
        }
    }

    @Override
    public void close() {
        release();
    }
}
