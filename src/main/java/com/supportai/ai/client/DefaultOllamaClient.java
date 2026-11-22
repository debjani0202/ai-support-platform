package com.supportai.ai.client;

import com.supportai.ai.OllamaConcurrencyLimiter;
import com.supportai.ai.resilience.AiCircuitBreaker;
import com.supportai.ai.resilience.AiCircuitBreakerOpenException;
import com.supportai.ai.resilience.CircuitBreakerToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Default implementation of {@link OllamaClient}.
 * Coordinates circuit breaker permits, concurrency throttling, fast generation options,
 * and observational health checks.
 */
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "ollama", matchIfMissing = true)
public class DefaultOllamaClient implements OllamaClient {

    private static final Logger log = LoggerFactory.getLogger(DefaultOllamaClient.class);

    private final String baseUrl;
    private final String model;
    private final Duration requestTimeout;
    private final Duration healthTimeout;
    private final OllamaConcurrencyLimiter concurrencyLimiter;
    private final AiCircuitBreaker circuitBreaker;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public DefaultOllamaClient(
            @Value("${app.ai.ollama.base-url}") String baseUrl,
            @Value("${app.ai.ollama.model}") String model,
            @Value("${app.ai.ollama.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${app.ai.ollama.request-timeout-ms:25000}") long requestTimeoutMs,
            @Value("${app.ai.ollama.health-timeout-ms:2000}") long healthTimeoutMs,
            OllamaConcurrencyLimiter concurrencyLimiter,
            AiCircuitBreaker circuitBreaker,
            ObjectMapper objectMapper
    ) {
        if (connectTimeoutMs <= 0) {
            throw new IllegalArgumentException(
                    "Ollama connect timeout must be positive, got: " + connectTimeoutMs);
        }
        if (requestTimeoutMs <= 0) {
            throw new IllegalArgumentException(
                    "Ollama request timeout must be positive, got: " + requestTimeoutMs);
        }
        if (healthTimeoutMs <= 0) {
            throw new IllegalArgumentException(
                    "Ollama health timeout must be positive, got: " + healthTimeoutMs);
        }
        if (concurrencyLimiter == null) {
            throw new IllegalArgumentException("Concurrency limiter must not be null");
        }
        if (circuitBreaker == null) {
            throw new IllegalArgumentException("Circuit breaker must not be null");
        }
        if (objectMapper == null) {
            throw new IllegalArgumentException("Object mapper must not be null");
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("Base URL must not be blank");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("Model must not be blank");
        }

        this.baseUrl = baseUrl;
        this.model = model;
        this.requestTimeout = Duration.ofMillis(requestTimeoutMs);
        this.healthTimeout = Duration.ofMillis(healthTimeoutMs);
        this.concurrencyLimiter = concurrencyLimiter;
        this.circuitBreaker = circuitBreaker;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
    }

    public DefaultOllamaClient(
            String baseUrl,
            String model,
            Duration requestTimeout,
            Duration healthTimeout,
            OllamaConcurrencyLimiter concurrencyLimiter,
            AiCircuitBreaker circuitBreaker,
            ObjectMapper objectMapper,
            HttpClient httpClient
    ) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("Base URL must not be blank");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("Model must not be blank");
        }
        if (requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero()) {
            throw new IllegalArgumentException("Ollama request timeout must be positive");
        }
        if (healthTimeout == null || healthTimeout.isNegative() || healthTimeout.isZero()) {
            throw new IllegalArgumentException("Ollama health timeout must be positive");
        }
        if (concurrencyLimiter == null) {
            throw new IllegalArgumentException("Concurrency limiter must not be null");
        }
        if (circuitBreaker == null) {
            throw new IllegalArgumentException("Circuit breaker must not be null");
        }
        if (objectMapper == null) {
            throw new IllegalArgumentException("Object mapper must not be null");
        }
        if (httpClient == null) {
            throw new IllegalArgumentException("HTTP client must not be null");
        }

        this.baseUrl = baseUrl;
        this.model = model;
        this.requestTimeout = requestTimeout;
        this.healthTimeout = healthTimeout;
        this.concurrencyLimiter = concurrencyLimiter;
        this.circuitBreaker = circuitBreaker;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    public DefaultOllamaClient(
            String baseUrl,
            String model,
            Duration requestTimeout,
            OllamaConcurrencyLimiter concurrencyLimiter,
            AiCircuitBreaker circuitBreaker,
            ObjectMapper objectMapper,
            HttpClient httpClient
    ) {
        this(
                baseUrl,
                model,
                requestTimeout,
                Duration.ofSeconds(2),
                concurrencyLimiter,
                circuitBreaker,
                objectMapper,
                httpClient
        );
    }

    public DefaultOllamaClient(
            String baseUrl,
            String model,
            Duration requestTimeout,
            OllamaConcurrencyLimiter concurrencyLimiter,
            ObjectMapper objectMapper,
            HttpClient httpClient
    ) {
        this(
                baseUrl,
                model,
                requestTimeout,
                concurrencyLimiter,
                new AiCircuitBreaker(3, Duration.ofSeconds(30), java.time.Clock.systemUTC()),
                objectMapper,
                httpClient
        );
    }

    @Override
    public int getAvailablePermits() {
        return concurrencyLimiter.availablePermits();
    }

    @Override
    public Duration getRequestTimeout() {
        return requestTimeout;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getModel() {
        return model;
    }

    public AiCircuitBreaker getCircuitBreaker() {
        return circuitBreaker;
    }

    @Override
    public String chat(List<OllamaChatMessage> messages, JsonNode responseSchema, OllamaChatOptions options) {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("Messages must not be null or empty");
        }

        // Step 1: Check circuit breaker state and acquire token
        CircuitBreakerToken token = circuitBreaker.tryAcquirePermission();
        if (token == null) {
            log.warn("AI Circuit Breaker rejected chat request (circuit OPEN or probe in flight)");
            throw new AiCircuitBreakerOpenException("AI Circuit Breaker is OPEN or probe in flight");
        }

        // Step 2: Attempt concurrency permit acquisition
        if (!concurrencyLimiter.tryAcquire()) {
            token.release();
            log.warn("Ollama classification capacity reached; failing fast");
            throw new IllegalStateException("Ollama classification capacity reached");
        }

        try {
            // Step 3: Check interruption before dispatch
            if (Thread.currentThread().isInterrupted()) {
                token.release();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Ollama request was interrupted before dispatch");
            }

            // Step 4: Serialize request payload
            var requestBody = objectMapper.createObjectNode();
            requestBody.put("model", model);

            var messagesArray = objectMapper.createArrayNode();
            for (OllamaChatMessage msg : messages) {
                var msgNode = objectMapper.createObjectNode();
                msgNode.put("role", msg.role());
                msgNode.put("content", msg.content());
                messagesArray.add(msgNode);
            }
            requestBody.set("messages", messagesArray);
            requestBody.put("stream", false);
            requestBody.put("think", false);

            if (responseSchema != null) {
                requestBody.set("format", responseSchema);
            }

            if (options != null) {
                var optionsNode = objectMapper.createObjectNode();
                optionsNode.put("num_predict", options.numPredict());
                if (options.temperature() == Math.floor(options.temperature())) {
                    optionsNode.put("temperature", (int) options.temperature());
                } else {
                    optionsNode.put("temperature", options.temperature());
                }
                requestBody.set("options", optionsNode);
            }

            String requestJson = objectMapper.writeValueAsString(requestBody);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl.replaceAll("/+$", "") + "/api/chat"))
                    .timeout(requestTimeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .build();

            // Step 5: Send HTTP request over the wire
            HttpResponse<String> response;
            try {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                token.recordFailure();
                throw new IllegalStateException("Ollama request was interrupted", e);
            } catch (IOException e) {
                token.recordFailure();
                throw new IllegalStateException("Could not communicate with Ollama", e);
            }

            // Step 6: Validate HTTP status
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                token.recordFailure();
                throw new OllamaHttpException(
                        response.statusCode(),
                        "Ollama returned HTTP status " + response.statusCode(),
                        response.body()
                );
            }

            // Step 7: Parse response JSON
            JsonNode responseJson;
            try {
                responseJson = objectMapper.readTree(response.body());
            } catch (Exception e) {
                token.recordFailure();
                throw new IllegalStateException("Could not parse Ollama response JSON", e);
            }

            String content = responseJson.path("message").path("content").asText("");

            // Step 8: Success
            token.recordSuccess();
            return content;

        } catch (Throwable t) {
            if (!token.isCompleted()) {
                token.release();
            }
            throw t;
        } finally {
            concurrencyLimiter.release();
        }
    }

    @Override
    public OllamaHealthStatus checkHealth() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl.replaceAll("/+$", "") + "/api/tags"))
                    .timeout(healthTimeout)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return OllamaHealthStatus.unreachable(
                        model,
                        "Ollama returned HTTP status " + response.statusCode()
                );
            }

            JsonNode rootNode = objectMapper.readTree(response.body());
            JsonNode modelsArray = rootNode.path("models");

            boolean modelFound = false;
            if (modelsArray.isArray()) {
                for (JsonNode m : modelsArray) {
                    String candidateName = m.path("name").asText("");
                    String candidateModel = m.path("model").asText("");
                    if (modelMatches(candidateName, model) || modelMatches(candidateModel, model)) {
                        modelFound = true;
                        break;
                    }
                }
            }

            if (modelFound) {
                return OllamaHealthStatus.healthy(model);
            } else {
                return OllamaHealthStatus.modelMissing(
                        model,
                        "Configured model '" + model + "' not found in Ollama tags library"
                );
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return OllamaHealthStatus.unreachable(model, "Ollama health check interrupted");
        } catch (IOException e) {
            return OllamaHealthStatus.unreachable(model, "Could not connect to Ollama: " + e.getMessage());
        } catch (Exception e) {
            return OllamaHealthStatus.unreachable(model, "Failed to parse Ollama response: " + e.getMessage());
        }
    }

    private boolean modelMatches(String candidate, String target) {
        if (candidate == null || target == null || candidate.isBlank() || target.isBlank()) {
            return false;
        }
        if (candidate.equalsIgnoreCase(target)) {
            return true;
        }
        if (candidate.equalsIgnoreCase(target + ":latest")) {
            return true;
        }
        if (target.equalsIgnoreCase(candidate + ":latest")) {
            return true;
        }
        return false;
    }
}
