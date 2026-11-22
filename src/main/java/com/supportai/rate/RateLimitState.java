package com.supportai.rate;

import java.util.Arrays;

/**
 * Thread-safe sliding-window rate limit state backed by a circular ring buffer (long[]).
 * Stores monotonic arrival timestamps and evaluates exact continuous sliding window boundaries
 * with zero bucket quantization and wrap-safe two's-complement arithmetic.
 */
public final class RateLimitState {

    private final int capacity;
    private final long windowNanos;
    private final long[] timestamps;
    private final RateLimitAnomalyLogger anomalyLogger;

    private int head;
    private int count;
    private long lastAccessNanos;
    private volatile boolean detached;

    public RateLimitState(int capacity, long windowNanos) {
        this(capacity, windowNanos, new RateLimitAnomalyLogger());
    }

    public RateLimitState(int capacity, long windowNanos, RateLimitAnomalyLogger anomalyLogger) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Capacity must be greater than zero, got: " + capacity);
        }
        if (windowNanos <= 0) {
            throw new IllegalArgumentException("Window duration must be greater than zero, got: " + windowNanos);
        }
        this.capacity = capacity;
        this.windowNanos = windowNanos;
        this.timestamps = new long[capacity];
        this.anomalyLogger = anomalyLogger != null ? anomalyLogger : new RateLimitAnomalyLogger();
        this.head = 0;
        this.count = 0;
        this.lastAccessNanos = 0L;
        this.detached = false;
    }

    /**
     * Attempts to acquire a permit at the given monotonic timestamp.
     * Must be called while holding the monitor on this instance.
     */
    public synchronized RateLimitResult tryAcquire(long nowNanos) {
        this.lastAccessNanos = nowNanos;

        // Case 1: Partially filled buffer (count < capacity)
        if (this.count < this.capacity) {
            int insertIndex = (this.head + this.count) % this.capacity;
            this.timestamps[insertIndex] = nowNanos;
            this.count++;
            return RateLimitResult.allowed(this.capacity - this.count);
        }

        // Case 2: Buffer at full capacity (count == capacity)
        long oldestTimestamp = this.timestamps[this.head];

        // Two's-complement subtraction-based elapsed time (wrap-safe across Long.MAX_VALUE -> Long.MIN_VALUE)
        long elapsedSinceOldest = nowNanos - oldestTimestamp;

        // Defensive check: negative elapsed time indicates an invalid timestamp or timer jump
        if (elapsedSinceOldest < 0) {
            this.anomalyLogger.logNegativeElapsed("RateLimitState", elapsedSinceOldest, nowNanos);
            // Self-heal: Discard invalid history, reset to single request, and allow current request
            this.head = 0;
            this.count = 1;
            this.timestamps[0] = nowNanos;
            this.lastAccessNanos = nowNanos;
            return RateLimitResult.allowed(this.capacity - 1);
        }

        // Window boundary check
        if (elapsedSinceOldest < this.windowNanos) {
            // Oldest request is still within the active window: REJECT
            long remainingNanos = this.windowNanos - elapsedSinceOldest;
            long retryAfterSeconds = calculateRetryAfter(remainingNanos);
            return RateLimitResult.rejected(retryAfterSeconds);
        }

        // Oldest request has aged out of window: ALLOW and overwrite slot at head
        this.timestamps[this.head] = nowNanos;
        this.head = (this.head + 1) % this.capacity;
        return RateLimitResult.allowed(0);
    }

    /**
     * Checks if this state is currently throttled (quota exhausted within active window)
     * without recording a new timestamp.
     */
    public synchronized RateLimitResult isThrottled(long nowNanos) {
        if (this.count < this.capacity) {
            return RateLimitResult.allowed(this.capacity - this.count);
        }

        long oldestTimestamp = this.timestamps[this.head];
        long elapsedSinceOldest = nowNanos - oldestTimestamp;

        if (elapsedSinceOldest < 0) {
            // Negative elapsed time indicates corrupt state; treated as not throttled
            return RateLimitResult.allowed(0);
        }

        if (elapsedSinceOldest < this.windowNanos) {
            long remainingNanos = this.windowNanos - elapsedSinceOldest;
            return RateLimitResult.rejected(calculateRetryAfter(remainingNanos));
        }

        return RateLimitResult.allowed(0);
    }

    /**
     * Calculates retry-after in whole seconds using integer quotient and remainder ceiling.
     * Enforces a minimum of 1 second.
     */
    public static long calculateRetryAfter(long remainingNanos) {
        if (remainingNanos <= 0) {
            return 1L;
        }
        long seconds = remainingNanos / 1_000_000_000L;
        long remainder = remainingNanos % 1_000_000_000L;
        long retryAfter = (remainder > 0) ? (seconds + 1L) : seconds;
        return Math.max(1L, retryAfter);
    }

    public synchronized long getLastAccessNanos() {
        return this.lastAccessNanos;
    }

    public synchronized int getCount() {
        return this.count;
    }

    public synchronized int getCapacity() {
        return this.capacity;
    }

    public boolean isDetached() {
        return this.detached;
    }

    public void setDetached(boolean detached) {
        this.detached = detached;
    }

    /**
     * Returns a snapshot of recorded timestamps in chronological order from oldest to newest.
     */
    public synchronized long[] getOrderedTimestampsSnapshot() {
        long[] result = new long[this.count];
        for (int i = 0; i < this.count; i++) {
            result[i] = this.timestamps[(this.head + i) % this.capacity];
        }
        return result;
    }
}
