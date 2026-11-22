package com.supportai.ai.client;

import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.List;

/**
 * Shared client interface for interacting with the local Ollama LLM service.
 * Enforces circuit breaking, concurrency throttling, fast generation options,
 * and structured JSON outputs.
 */
public interface OllamaClient {

    /**
     * Executes a structured chat completion against the Ollama /api/chat endpoint.
     *
     * @param messages       the conversation messages (system, user, assistant)
     * @param responseSchema the optional JSON schema for structured output (format field)
     * @param options        generation options (temperature, num_predict)
     * @return the raw content string returned in message.content by Ollama
     * @throws com.supportai.ai.resilience.AiCircuitBreakerOpenException if the circuit breaker is OPEN
     * @throws IllegalStateException if concurrency limits are saturated, request is interrupted, or network fails
     * @throws OllamaHttpException if Ollama responds with a non-2xx status code
     */
    String chat(List<OllamaChatMessage> messages, JsonNode responseSchema, OllamaChatOptions options);

    /**
     * Observational health probe to verify connectivity to Ollama and availability of the configured model.
     * Does NOT consume concurrency permits and does NOT alter circuit breaker state.
     *
     * @return the health status of Ollama and the model
     */
    OllamaHealthStatus checkHealth();

    /**
     * Returns the number of currently available concurrency permits.
     */
    int getAvailablePermits();

    /**
     * Returns the configured HTTP request timeout for classification calls.
     */
    Duration getRequestTimeout();
}
