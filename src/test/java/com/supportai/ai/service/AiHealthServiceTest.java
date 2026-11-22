package com.supportai.ai.service;

import com.supportai.ai.client.OllamaClient;
import com.supportai.ai.client.OllamaHealthStatus;
import com.supportai.ai.dto.AiHealthResponse;
import com.supportai.ai.resilience.AiCircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiHealthServiceTest {

    private OllamaClient ollamaClient;
    private MutableTestClock clock;
    private AiCircuitBreaker circuitBreaker;
    private AiHealthService healthService;

    @BeforeEach
    void setUp() {
        ollamaClient = mock(OllamaClient.class);
        clock = new MutableTestClock(Instant.parse("2026-01-01T00:00:00Z"));
        circuitBreaker = new AiCircuitBreaker(3, Duration.ofSeconds(30), clock);
        healthService = new AiHealthService(ollamaClient, circuitBreaker);
    }

    @Test
    @DisplayName("checkHealth returns HTTP 200 and UP when Ollama is reachable, model is available, and circuit is CLOSED")
    void checkHealthReturns200AndUpWhenHealthy() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.healthy("qwen3:4b"));

        ResponseEntity<AiHealthResponse> response = healthService.checkHealth();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("UP", response.getBody().status());
        assertTrue(response.getBody().reachable());
        assertTrue(response.getBody().modelAvailable());
        assertEquals("qwen3:4b", response.getBody().model());
        assertEquals("CLOSED", response.getBody().circuitBreakerState());
        assertEquals("AI classification dependency is operational", response.getBody().details());
    }

    @Test
    @DisplayName("checkHealth returns HTTP 503 and DOWN when Ollama is reachable but configured model is missing")
    void checkHealthReturns503WhenModelMissing() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.modelMissing("qwen3:4b", "Model qwen3:4b missing"));

        ResponseEntity<AiHealthResponse> response = healthService.checkHealth();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("DOWN", response.getBody().status());
        assertTrue(response.getBody().reachable());
        assertFalse(response.getBody().modelAvailable());
        assertEquals("qwen3:4b", response.getBody().model());
        assertEquals("CLOSED", response.getBody().circuitBreakerState());
        assertEquals("Configured AI model is not available", response.getBody().details());
    }

    @Test
    @DisplayName("checkHealth returns HTTP 503 and DOWN when Ollama service is unreachable")
    void checkHealthReturns503WhenOllamaUnreachable() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.unreachable("qwen3:4b", "Connection refused: internal error"));

        ResponseEntity<AiHealthResponse> response = healthService.checkHealth();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("DOWN", response.getBody().status());
        assertFalse(response.getBody().reachable());
        assertFalse(response.getBody().modelAvailable());
        assertEquals("qwen3:4b", response.getBody().model());
        assertEquals("CLOSED", response.getBody().circuitBreakerState());
        assertEquals("Ollama service is unreachable", response.getBody().details());
    }

    @Test
    @DisplayName("checkHealth returns HTTP 503 and DOWN when AI circuit breaker is OPEN")
    void checkHealthReturns503WhenCircuitBreakerOpen() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.healthy("qwen3:4b"));

        // Trip circuit breaker to OPEN
        tripCircuitBreaker();
        assertEquals(AiCircuitBreaker.State.OPEN, circuitBreaker.getState());

        ResponseEntity<AiHealthResponse> response = healthService.checkHealth();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("DOWN", response.getBody().status());
        assertTrue(response.getBody().reachable());
        assertTrue(response.getBody().modelAvailable());
        assertEquals("OPEN", response.getBody().circuitBreakerState());
        assertTrue(response.getBody().details().contains("AI circuit breaker is OPEN"));
    }

    @Test
    @DisplayName("checkHealth returns HTTP 503 and DOWN when circuit breaker is effectively HALF_OPEN")
    void checkHealthReturns503WhenCircuitBreakerHalfOpen() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.healthy("qwen3:4b"));

        // Trip circuit breaker to OPEN
        tripCircuitBreaker();
        assertEquals(1L, circuitBreaker.getStateGeneration());

        // Advance clock past cooldown (effective state is HALF_OPEN, actual state is OPEN)
        clock.advance(Duration.ofSeconds(31));

        ResponseEntity<AiHealthResponse> response = healthService.checkHealth();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("DOWN", response.getBody().status());
        assertEquals("HALF_OPEN", response.getBody().circuitBreakerState());
        assertTrue(response.getBody().details().contains("AI circuit breaker is HALF_OPEN"));
    }

    @Test
    @DisplayName("checkHealth does NOT mutate circuit breaker state, generation, or probe ownership")
    void checkHealthDoesNotMutateCircuitBreaker() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.healthy("qwen3:4b"));

        tripCircuitBreaker();
        long generationBefore = circuitBreaker.getStateGeneration();
        clock.advance(Duration.ofSeconds(35));

        for (int i = 0; i < 25; i++) {
            ResponseEntity<AiHealthResponse> resp = healthService.checkHealth();
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, resp.getStatusCode());
        }

        // Circuit breaker actual state must remain OPEN and generation must not increment
        assertEquals(generationBefore, circuitBreaker.getStateGeneration(), "Generation must not change on health checks");
        assertFalse(circuitBreaker.isHalfOpenProbeInFlight(), "No probe should be claimed by health check");
    }

    @Test
    @DisplayName("checkHealth does NOT alter consecutive failure count")
    void checkHealthDoesNotAlterFailureCount() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.unreachable("qwen3:4b", "Down"));

        circuitBreaker.tryAcquirePermission().recordFailure();
        assertEquals(1, circuitBreaker.getConsecutiveFailures());

        healthService.checkHealth();

        assertEquals(1, circuitBreaker.getConsecutiveFailures(), "Failure count must not be modified by health checks");
    }

    @Test
    @DisplayName("Safe generic details are returned without exposing internal errors or sensitive text")
    void safeGenericDetailsReturned() {
        when(ollamaClient.checkHealth())
                .thenReturn(OllamaHealthStatus.unreachable("qwen3:4b", "Internal password failed / secret stacktrace"));

        ResponseEntity<AiHealthResponse> response = healthService.checkHealth();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        // Must NOT leak internal exception text
        assertFalse(response.getBody().details().contains("password"));
        assertFalse(response.getBody().details().contains("secret"));
        assertFalse(response.getBody().details().contains("stacktrace"));
        assertEquals("Ollama service is unreachable", response.getBody().details());
    }

    private void tripCircuitBreaker() {
        for (int i = 0; i < 3; i++) {
            circuitBreaker.tryAcquirePermission().recordFailure();
        }
    }

    private static class MutableTestClock extends Clock {
        private Instant instant;
        private final ZoneId zone = ZoneOffset.UTC;

        MutableTestClock(Instant start) {
            this.instant = start;
        }

        void advance(Duration d) {
            this.instant = this.instant.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
