package com.supportai.rate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe logger for timer anomalies and negative elapsed durations.
 * Uses atomic CAS to log the first anomaly immediately (even with negative ticker values)
 * and rate-limits subsequent logs to prevent log flooding.
 */
public class RateLimitAnomalyLogger {

    private static final Logger log = LoggerFactory.getLogger(RateLimitAnomalyLogger.class);
    private static final long DEFAULT_COOLDOWN_NANOS = Duration.ofMinutes(1).toNanos();

    private record LogState(boolean initialized, long lastLogNanos, long suppressedCount) {}

    private final long cooldownNanos;
    private final AtomicReference<LogState> stateRef;

    public RateLimitAnomalyLogger() {
        this(DEFAULT_COOLDOWN_NANOS);
    }

    public RateLimitAnomalyLogger(long cooldownNanos) {
        this.cooldownNanos = cooldownNanos;
        this.stateRef = new AtomicReference<>(new LogState(false, 0L, 0L));
    }

    public void logNegativeElapsed(String component, long elapsedNanos, long nowNanos) {
        while (true) {
            LogState current = stateRef.get();

            // First anomaly ever: always log immediately
            if (!current.initialized()) {
                LogState next = new LogState(true, nowNanos, 0L);
                if (stateRef.compareAndSet(current, next)) {
                    log.warn("[{}] Negative elapsed time anomaly detected: {} ns. Resetting state.",
                            component, elapsedNanos);
                    return;
                }
                // Lost CAS race to another thread logging the first warning: retry loop
                continue;
            }

            // Subsequent anomalies: check subtraction-based elapsed cooldown (wrap-safe)
            long elapsedSinceLastLog = nowNanos - current.lastLogNanos();
            if (elapsedSinceLastLog >= cooldownNanos) {
                LogState next = new LogState(true, nowNanos, 0L);
                if (stateRef.compareAndSet(current, next)) {
                    log.warn("[{}] Negative elapsed time anomaly detected: {} ns. Resetting state. (Suppressed {} anomalies during cooldown)",
                            component, elapsedNanos, current.suppressedCount());
                    return;
                }
                continue;
            }

            // In cooldown: increment suppressed count atomically
            LogState next = new LogState(true, current.lastLogNanos(), current.suppressedCount() + 1);
            if (stateRef.compareAndSet(current, next)) {
                return;
            }
        }
    }

    public long getSuppressedCount() {
        return stateRef.get().suppressedCount();
    }

    public boolean isInitialized() {
        return stateRef.get().initialized();
    }
}
