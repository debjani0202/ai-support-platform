package com.supportai.ai;

import com.supportai.ai.client.DefaultOllamaClient;
import com.supportai.ai.client.OllamaChatMessage;
import com.supportai.ai.client.OllamaChatOptions;
import com.supportai.ai.client.OllamaClient;
import com.supportai.ticket.entity.TicketCategory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "ollama", matchIfMissing = true)
public class OllamaTicketCategoryClassifier implements TicketCategoryClassifier {

    private static final Logger log = LoggerFactory.getLogger(OllamaTicketCategoryClassifier.class);

    private final OllamaClient ollamaClient;
    private final ObjectMapper objectMapper;

    // Primary constructor used by Spring Boot
    @Autowired
    public OllamaTicketCategoryClassifier(OllamaClient ollamaClient, ObjectMapper objectMapper) {
        if (ollamaClient == null) {
            throw new IllegalArgumentException("Ollama client must not be null");
        }
        if (objectMapper == null) {
            throw new IllegalArgumentException("Object mapper must not be null");
        }
        this.ollamaClient = ollamaClient;
        this.objectMapper = objectMapper;
    }

    // Constructor for backwards compatibility and test verification with raw timeouts
    public OllamaTicketCategoryClassifier(
            String baseUrl,
            String model,
            long connectTimeoutMs,
            long requestTimeoutMs,
            OllamaConcurrencyLimiter concurrencyLimiter,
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
        if (concurrencyLimiter == null) {
            throw new IllegalArgumentException("Concurrency limiter must not be null");
        }
        if (objectMapper == null) {
            throw new IllegalArgumentException("Object mapper must not be null");
        }

        this.ollamaClient = new DefaultOllamaClient(
                baseUrl,
                model,
                Duration.ofMillis(requestTimeoutMs),
                concurrencyLimiter,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs)).build()
        );
        this.objectMapper = objectMapper;
    }

    // Constructor for unit tests to provide a custom HTTP client and default test timeouts/concurrency
    OllamaTicketCategoryClassifier(
            String baseUrl,
            String model,
            ObjectMapper objectMapper,
            HttpClient httpClient
    ) {
        this(
                baseUrl,
                model,
                Duration.ofMillis(10000),
                new OllamaConcurrencyLimiter(2),
                objectMapper,
                httpClient
        );
    }

    // Constructor for unit tests to configure timeout, concurrency limiter, and custom HTTP client
    OllamaTicketCategoryClassifier(
            String baseUrl,
            String model,
            Duration requestTimeout,
            OllamaConcurrencyLimiter concurrencyLimiter,
            ObjectMapper objectMapper,
            HttpClient httpClient
    ) {
        if (requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero()) {
            throw new IllegalArgumentException("Ollama request timeout must be positive");
        }
        if (concurrencyLimiter == null) {
            throw new IllegalArgumentException("Concurrency limiter must not be null");
        }
        if (objectMapper == null) {
            throw new IllegalArgumentException("Object mapper must not be null");
        }
        if (httpClient == null) {
            throw new IllegalArgumentException("HTTP client must not be null");
        }

        this.ollamaClient = new DefaultOllamaClient(
                baseUrl,
                model,
                requestTimeout,
                concurrencyLimiter,
                objectMapper,
                httpClient
        );
        this.objectMapper = objectMapper;
    }

    Duration getRequestTimeout() {
        return ollamaClient.getRequestTimeout();
    }

    int getAvailablePermits() {
        return ollamaClient.getAvailablePermits();
    }

    @Override
    public TicketCategory classify(String title, String description) {
        log.info("Ollama ticket category classification requested");

        String prompt = """
                You classify customer support tickets. Choose exactly one category based on the main problem described.

                Category definitions:
                - ACCOUNT_ACCESS: Login failures, password problems, account lockouts, or authentication issues.
                - PAYMENT: Payment transactions, duplicate charges, failed payments, refunds, or payment processing problems.
                - TECHNICAL_ISSUE: General technical difficulties, slow performance, or connectivity problems without a specific software defect.
                - BUG_REPORT: The application crashes, calculates an incorrect result, displays incorrect data, or behaves unexpectedly.
                - FEATURE_REQUEST: Requests for new functionality that does not currently exist, or explicit improvements to existing functionality.
                - GENERAL_QUERY: General questions, including how to use or access existing functionality.


                Important classification rules:
                - If the application crashes or produces an incorrect calculation or result, choose BUG_REPORT.
                - If a payment transaction is duplicated, fails, or is processed incorrectly, choose PAYMENT.
                - Do not choose PAYMENT merely because a ticket mentions an invoice, bill, or amount. If the software calculates the amount incorrectly, choose BUG_REPORT.
                - If the application is slow or cannot connect, choose TECHNICAL_ISSUE unless a specific software defect is described.
                - Choose ACCOUNT_ACCESS only when the main problem concerns login, authentication, passwords, or account access.
                - If the user asks how to use or change an existing feature, choose GENERAL_QUERY.
                - If the user asks to add functionality that does not exist, choose FEATURE_REQUEST.
                - Classify the underlying problem, not just individual keywords.
                - Return only the category name in the required JSON format.

                Title: %s
                Description: %s
                """.formatted(title, description);

        var categories = objectMapper.createArrayNode();
        categories.add("ACCOUNT_ACCESS");
        categories.add("PAYMENT");
        categories.add("TECHNICAL_ISSUE");
        categories.add("BUG_REPORT");
        categories.add("FEATURE_REQUEST");
        categories.add("GENERAL_QUERY");

        var format = objectMapper.createObjectNode();
        format.put("type", "object");

        var properties = objectMapper.createObjectNode();
        var categorySchema = objectMapper.createObjectNode();
        categorySchema.put("type", "string");
        categorySchema.set("enum", categories);
        properties.set("category", categorySchema);

        format.set("properties", properties);

        var required = objectMapper.createArrayNode();
        required.add("category");
        format.set("required", required);
        format.put("additionalProperties", false);

        var options = OllamaChatOptions.deterministic(50);
        List<OllamaChatMessage> messages = List.of(OllamaChatMessage.user(prompt));

        String content = ollamaClient.chat(messages, format, options);

        JsonNode categoryJson;
        try {
            categoryJson = objectMapper.readTree(content);
        } catch (Exception exception) {
            throw new IllegalStateException("Ollama returned an invalid ticket category", exception);
        }

        String categoryText = categoryJson.path("category").asText("").trim();

        try {
            TicketCategory category = TicketCategory.valueOf(categoryText.toUpperCase(Locale.ROOT));
            log.info("Ollama returned ticket category: {}", category);
            return category;
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Ollama returned an invalid ticket category");
        }
    }
}
