package com.supportai.rate;

/**
 * Immutable evaluation result for a rate-limit check.
 *
 * @param isAllowed whether the request is allowed
 * @param retryAfterSeconds remaining seconds until the window allows new requests (if rejected)
 * @param remainingQuota remaining allowed requests within the active window (if allowed)
 */
public record RateLimitResult(
        boolean isAllowed,
        long retryAfterSeconds,
        long remainingQuota
) {

    public static RateLimitResult allowed(long remainingQuota) {
        return new RateLimitResult(true, 0L, Math.max(0L, remainingQuota));
    }

    public static RateLimitResult rejected(long retryAfterSeconds) {
        return new RateLimitResult(false, Math.max(1L, retryAfterSeconds), 0L);
    }
}
