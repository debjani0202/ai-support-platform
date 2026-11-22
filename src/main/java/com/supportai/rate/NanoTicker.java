package com.supportai.rate;

/**
 * Functional interface providing a monotonic nanosecond time source.
 * Allows injecting deterministic test tickers into rate limiting components.
 */
@FunctionalInterface
public interface NanoTicker {

    /**
     * Reads the current monotonic time in nanoseconds.
     *
     * @return current monotonic nanoseconds
     */
    long read();

    /**
     * Production ticker delegating to {@link System#nanoTime()}.
     */
    NanoTicker SYSTEM = System::nanoTime;
}
