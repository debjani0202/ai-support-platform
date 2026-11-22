package com.supportai.rate;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Concurrency-safe, lock-free global emergency fallback limiter using an immutable epoch-and-counter record
 * held in an {@link AtomicReference}. Employs wrap-safe monotonic elapsed-time subtraction from an origin,
 * atomic compare-and-set updates, and automatic retry on stale epoch reads.
 */
public final class AtomicGlobalFallbackLimiter {

    private final int ceilingLimit;
    private final long windowNanos;
    private final NanoTicker ticker;
    private final long originNanos;
    private final Consumer<Long> onEpochSampledHook;

    private record EpochState(long epochIndex, int count) {}

    private final AtomicReference<EpochState> stateRef;

    public AtomicGlobalFallbackLimiter(int ceilingLimit, Duration window, NanoTicker ticker) {
        this(ceilingLimit, window, ticker, epoch -> {});
    }

    AtomicGlobalFallbackLimiter(int ceilingLimit, Duration window, NanoTicker ticker, Consumer<Long> onEpochSampledHook) {
        if (ceilingLimit <= 0) {
            throw new IllegalArgumentException("Ceiling limit must be greater than zero, got: " + ceilingLimit);
        }
        Objects.requireNonNull(window, "window must not be null");
        Objects.requireNonNull(ticker, "ticker must not be null");
        this.ceilingLimit = ceilingLimit;
        this.windowNanos = window.toNanos();
        this.ticker = ticker;
        this.originNanos = ticker.read();
        this.onEpochSampledHook = onEpochSampledHook != null ? onEpochSampledHook : epoch -> {};
        this.stateRef = new AtomicReference<>(new EpochState(0L, 0));
    }

    public RateLimitResult tryAcquire() {
        while (true) {
            long now = ticker.read();
            // Two's-complement elapsed duration from startup origin (wrap-safe)
            long elapsedNanos = now - originNanos;
            if (elapsedNanos < 0) {
                elapsedNanos = 0L;
            }

            long currentEpoch = elapsedNanos / windowNanos;

            // Synchronization hook for deterministic concurrency testing
            onEpochSampledHook.accept(currentEpoch);

            EpochState current = stateRef.get();

            // Case 1: Monotonic time has crossed into a new epoch window
            if (currentEpoch > current.epochIndex()) {
                EpochState next = new EpochState(currentEpoch, 1);
                if (stateRef.compareAndSet(current, next)) {
                    return (1 <= ceilingLimit)
                            ? RateLimitResult.allowed(ceilingLimit - 1)
                            : RateLimitResult.rejected(calculateRetryAfter(elapsedNanos));
                }
                // Lost CAS race to a concurrent rollover: retry with fresh timestamp
                continue;
            }

            // Case 2: In active epoch window
            if (currentEpoch == current.epochIndex()) {
                if (current.count() >= ceilingLimit) {
                    return RateLimitResult.rejected(calculateRetryAfter(elapsedNanos));
                }
                EpochState next = new EpochState(currentEpoch, current.count() + 1);
                if (stateRef.compareAndSet(current, next)) {
                    return RateLimitResult.allowed(ceilingLimit - next.count());
                }
                // Lost CAS race to another increment or rollover: retry with fresh timestamp
                continue;
            }

            // Case 3: currentEpoch < current.epochIndex()
            // Thread sampled elapsedNanos before another thread advanced the epoch.
            // Retry with fresh timestamp. Never reject.
        }
    }

    public long calculateRetryAfter(long elapsedNanos) {
        long nanosIntoEpoch = elapsedNanos % windowNanos;
        long remainingNanos = windowNanos - nanosIntoEpoch;
        return RateLimitState.calculateRetryAfter(remainingNanos);
    }

    public long getCurrentEpoch() {
        return stateRef.get().epochIndex();
    }

    public int getCurrentCount() {
        return stateRef.get().count();
    }

    public int getCeilingLimit() {
        return ceilingLimit;
    }
}
