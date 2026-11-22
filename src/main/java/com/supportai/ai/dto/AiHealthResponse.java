package com.supportai.ai.dto;

/**
 * Structured response for the AI classification dependency health check endpoint (GET /api/ai/health).
 */
public record AiHealthResponse(
        String status,
        boolean reachable,
        boolean modelAvailable,
        String model,
        String circuitBreakerState,
        String details
) {

    public static AiHealthResponse up(
            String model,
            String circuitBreakerState,
            String details
    ) {
        return new AiHealthResponse("UP", true, true, model, circuitBreakerState, details);
    }

    public static AiHealthResponse down(
            boolean reachable,
            boolean modelAvailable,
            String model,
            String circuitBreakerState,
            String details
    ) {
        return new AiHealthResponse("DOWN", reachable, modelAvailable, model, circuitBreakerState, details);
    }
}
