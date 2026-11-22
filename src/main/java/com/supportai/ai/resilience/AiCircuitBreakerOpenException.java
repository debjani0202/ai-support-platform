package com.supportai.ai.resilience;

/**
 * Exception thrown when an AI request is rejected because the circuit breaker is OPEN.
 */
public class AiCircuitBreakerOpenException extends RuntimeException {

    public AiCircuitBreakerOpenException(String message) {
        super(message);
    }

    public AiCircuitBreakerOpenException(String message, Throwable cause) {
        super(message, cause);
    }
}
