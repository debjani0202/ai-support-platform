package com.supportai.ai.service;

import com.supportai.ai.client.OllamaClient;
import com.supportai.ai.client.OllamaHealthStatus;
import com.supportai.ai.dto.AiHealthResponse;
import com.supportai.ai.resilience.AiCircuitBreaker;
import com.supportai.ai.resilience.PassiveHealthSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

/**
 * Service providing observational health monitoring for the AI classification dependency.
 * Evaluates Ollama connectivity, model availability, and circuit breaker state without
 * mutating circuit state, acquiring tokens, or consuming concurrency permits.
 */
@Service
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "ollama", matchIfMissing = true)
public class AiHealthService {

    private static final Logger log = LoggerFactory.getLogger(AiHealthService.class);

    private final OllamaClient ollamaClient;
    private final AiCircuitBreaker circuitBreaker;

    public AiHealthService(OllamaClient ollamaClient, AiCircuitBreaker circuitBreaker) {
        if (ollamaClient == null) {
            throw new IllegalArgumentException("OllamaClient must not be null");
        }
        if (circuitBreaker == null) {
            throw new IllegalArgumentException("AiCircuitBreaker must not be null");
        }
        this.ollamaClient = ollamaClient;
        this.circuitBreaker = circuitBreaker;
    }

    /**
     * Observational health evaluation for GET /api/ai/health.
     * Does not mutate circuit breaker state, does not acquire or complete tokens,
     * and does not acquire semaphore permits.
     */
    public ResponseEntity<AiHealthResponse> checkHealth() {
        // 1. Passive observational snapshot of the circuit breaker (purely read-only)
        PassiveHealthSnapshot cbSnapshot = circuitBreaker.getPassiveSnapshot();
        AiCircuitBreaker.State effectiveCbState = cbSnapshot.effectiveState();
        String cbStateString = effectiveCbState.name();

        // 2. Observational probe to Ollama /api/tags (2s timeout, no semaphore, no CB accounting)
        OllamaHealthStatus ollamaStatus = ollamaClient.checkHealth();

        boolean reachable = ollamaStatus.reachable();
        boolean modelAvailable = ollamaStatus.modelAvailable();
        String model = ollamaStatus.model();

        boolean isCircuitClosed = (effectiveCbState == AiCircuitBreaker.State.CLOSED);

        // Overall status is UP (HTTP 200) only when Ollama is reachable, model is available, and circuit is CLOSED
        if (reachable && modelAvailable && isCircuitClosed) {
            log.debug("AI health check: UP (model: {}, CB: {})", model, cbStateString);
            AiHealthResponse body = AiHealthResponse.up(
                    model,
                    cbStateString,
                    "AI classification dependency is operational"
            );
            return ResponseEntity.ok(body);
        }

        // Otherwise DOWN (HTTP 503 Service Unavailable)
        log.warn("AI health check: DOWN (reachable: {}, modelAvailable: {}, CB: {})",
                reachable, modelAvailable, cbStateString);

        String safeDetails;
        if (!isCircuitClosed) {
            safeDetails = "AI circuit breaker is " + cbStateString;
        } else if (!reachable) {
            safeDetails = "Ollama service is unreachable";
        } else if (!modelAvailable) {
            safeDetails = "Configured AI model is not available";
        } else {
            safeDetails = "AI classification dependency is unavailable";
        }

        AiHealthResponse body = AiHealthResponse.down(
                reachable,
                modelAvailable,
                model,
                cbStateString,
                safeDetails
        );
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }
}
