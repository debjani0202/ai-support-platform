package com.supportai.rate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe, bounded in-memory registry of rate-limit states.
 * Enforces hard capacity limits using atomic slot reservation before state publication,
 * safe non-active eviction with monitor synchronization, and detached-state lifecycle protection.
 */
public class RateLimitRegistry {

    private static final Logger log = LoggerFactory.getLogger(RateLimitRegistry.class);

    private final int maxEntries;
    private final long defaultWindowNanos;
    private final NanoTicker ticker;
    private final AtomicGlobalFallbackLimiter fallbackLimiter;
    private final RateLimitAnomalyLogger anomalyLogger;

    private final ConcurrentHashMap<String, RateLimitState> map;
    private final AtomicInteger allocatedSlots;

    public RateLimitRegistry(
            int maxEntries,
            long defaultWindowNanos,
            NanoTicker ticker,
            AtomicGlobalFallbackLimiter fallbackLimiter,
            RateLimitAnomalyLogger anomalyLogger
    ) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be greater than zero, got: " + maxEntries);
        }
        if (defaultWindowNanos <= 0) {
            throw new IllegalArgumentException("defaultWindowNanos must be greater than zero, got: " + defaultWindowNanos);
        }
        this.maxEntries = maxEntries;
        this.defaultWindowNanos = defaultWindowNanos;
        this.ticker = Objects.requireNonNull(ticker, "ticker must not be null");
        this.fallbackLimiter = fallbackLimiter;
        this.anomalyLogger = anomalyLogger != null ? anomalyLogger : new RateLimitAnomalyLogger();
        this.map = new ConcurrentHashMap<>();
        this.allocatedSlots = new AtomicInteger(0);
    }

    public RateLimitResult processKey(String key, int capacity, long windowNanos) {
        if (key == null || key.isBlank()) {
            return RateLimitResult.allowed(0);
        }

        while (true) {
            // Fast path: Key is already tracked
            RateLimitState existing = map.get(key);
            if (existing != null) {
                synchronized (existing) {
                    if (existing.isDetached()) {
                        continue; // Evicted while waiting for monitor: retry
                    }
                    long nowNanos = ticker.read();
                    return existing.tryAcquire(nowNanos);
                }
            }

            // Slow path: Key not present. Atomically reserve a slot using bounded CAS.
            while (true) {
                int currentSlots = allocatedSlots.get();
                if (currentSlots >= maxEntries) {
                    boolean evicted = tryEvictOneExpiredEntry();
                    if (!evicted) {
                        // Registry saturated with active entries: route to global fallback
                        return routeToFallback();
                    }
                    continue; // Eviction freed a slot; retry reservation loop
                }

                if (allocatedSlots.compareAndSet(currentSlots, currentSlots + 1)) {
                    break; // Successfully reserved slot without ever exceeding maxEntries
                }
            }

            // Instantiate empty state
            RateLimitState newState = new RateLimitState(capacity, windowNanos, anomalyLogger);
            RateLimitState stateToProcess;

            // ACQUIRE MONITOR BEFORE PUBLICATION to prevent eviction races
            synchronized (newState) {
                RateLimitState prior = map.putIfAbsent(key, newState);
                if (prior != null) {
                    // Another thread concurrently inserted the key: release unneeded reserved slot
                    allocatedSlots.decrementAndGet();
                    stateToProcess = prior;
                } else {
                    // Successfully published newState to map while holding its monitor.
                    // Initialize and record the first request immediately before releasing monitor.
                    long nowNanos = ticker.read();
                    return newState.tryAcquire(nowNanos);
                }
            }

            // If another thread won the publication race:
            synchronized (stateToProcess) {
                if (stateToProcess.isDetached()) {
                    continue; // State was detached by eviction: retry loop
                }
                long nowNanos = ticker.read();
                return stateToProcess.tryAcquire(nowNanos);
            }
        }
    }

    /**
     * Inspects whether the given key is currently throttled without recording a new request.
     */
    public RateLimitResult isThrottled(String key, int capacity, long windowNanos) {
        if (key == null || key.isBlank()) {
            return RateLimitResult.allowed(0);
        }
        RateLimitState state = map.get(key);
        if (state == null) {
            return RateLimitResult.allowed(capacity);
        }
        synchronized (state) {
            if (state.isDetached()) {
                return RateLimitResult.allowed(capacity);
            }
            long nowNanos = ticker.read();
            return state.isThrottled(nowNanos);
        }
    }

    /**
     * Records a failed attempt for an account identifier without allowing/rejecting at the filter level.
     */
    public RateLimitResult recordFailure(String key, int capacity, long windowNanos) {
        return processKey(key, capacity, windowNanos);
    }

    /**
     * Resets/removes a key's rate-limiting state on successful authentication.
     */
    public void reset(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        RateLimitState state = map.get(key);
        if (state != null) {
            synchronized (state) {
                if (!state.isDetached()) {
                    boolean removed = map.remove(key, state);
                    if (removed) {
                        state.setDetached(true);
                        allocatedSlots.decrementAndGet();
                    }
                }
            }
        }
    }

    /**
     * Attempts to evict a single expired entry to free capacity under memory pressure.
     */
    public boolean tryEvictOneExpiredEntry() {
        long now = ticker.read();
        Iterator<Map.Entry<String, RateLimitState>> it = map.entrySet().iterator();
        int scanned = 0;

        while (it.hasNext() && scanned++ < 32) {
            Map.Entry<String, RateLimitState> entry = it.next();
            RateLimitState state = entry.getValue();

            long preElapsed = now - state.getLastAccessNanos();
            if (preElapsed >= defaultWindowNanos || preElapsed < 0) {
                synchronized (state) {
                    if (state.isDetached()) {
                        continue;
                    }
                    long freshNow = ticker.read();
                    long freshElapsed = freshNow - state.getLastAccessNanos();
                    if (freshElapsed >= defaultWindowNanos || freshElapsed < 0) {
                        boolean removed = map.remove(entry.getKey(), state);
                        if (removed) {
                            state.setDetached(true);
                            allocatedSlots.decrementAndGet();
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Scheduled maintenance sweep: iterates over all entries and safely removes expired or corrupted entries.
     */
    public int sweepExpiredEntries() {
        long now = ticker.read();
        int evictedCount = 0;

        for (Map.Entry<String, RateLimitState> entry : map.entrySet()) {
            RateLimitState state = entry.getValue();
            long preElapsed = now - state.getLastAccessNanos();
            if (preElapsed >= defaultWindowNanos || preElapsed < 0) {
                synchronized (state) {
                    if (state.isDetached()) {
                        continue;
                    }
                    long freshNow = ticker.read();
                    long freshElapsed = freshNow - state.getLastAccessNanos();
                    if (freshElapsed >= defaultWindowNanos || freshElapsed < 0) {
                        boolean removed = map.remove(entry.getKey(), state);
                        if (removed) {
                            state.setDetached(true);
                            allocatedSlots.decrementAndGet();
                            evictedCount++;
                        }
                    }
                }
            }
        }
        return evictedCount;
    }

    private RateLimitResult routeToFallback() {
        if (fallbackLimiter != null) {
            return fallbackLimiter.tryAcquire();
        }
        return RateLimitResult.rejected(60);
    }

    public int getAllocatedSlots() {
        return allocatedSlots.get();
    }

    public int getMapSize() {
        return map.size();
    }

    public int getMaxEntries() {
        return maxEntries;
    }

    public boolean containsKey(String key) {
        return map.containsKey(key);
    }
}
