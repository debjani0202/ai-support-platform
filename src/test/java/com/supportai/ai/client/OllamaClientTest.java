package com.supportai.ai.client;

import com.supportai.ai.OllamaConcurrencyLimiter;
import com.supportai.ai.resilience.AiCircuitBreaker;
import com.supportai.ai.resilience.AiCircuitBreakerOpenException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OllamaClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static class SettableClock extends Clock {
        private Instant now;
        private final ZoneOffset zone = ZoneOffset.UTC;

        SettableClock(Instant start) {
            this.now = start;
        }

        @Override
        public ZoneOffset getZone() {
            return zone;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }

        void advance(Duration duration) {
            this.now = this.now.plus(duration);
        }
    }

    private String chatResponse(String content) throws IOException {
        var root = objectMapper.createObjectNode();
        root.putObject("message").put("content", content);
        return objectMapper.writeValueAsString(root);
    }

    @SuppressWarnings("unchecked")
    private HttpClient mockHttpClient(String responseBody, int statusCode)
            throws IOException, InterruptedException {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        when(response.statusCode()).thenReturn(statusCode);
        when(response.body()).thenReturn(responseBody);

        when(httpClient.send(
                any(HttpRequest.class),
                any(HttpResponse.BodyHandler.class)
        )).thenReturn(response);

        return httpClient;
    }

    private DefaultOllamaClient createClient(
            HttpClient httpClient,
            AiCircuitBreaker circuitBreaker,
            OllamaConcurrencyLimiter limiter
    ) {
        return new DefaultOllamaClient(
                "http://localhost:11434",
                "qwen3:4b",
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                limiter,
                circuitBreaker,
                objectMapper,
                httpClient
        );
    }

    // --- Happy Path and Payload Verification Tests ---

    @Test
    @DisplayName("chat returns content on HTTP 200 and preserves circuit breaker CLOSED")
    void chatReturnsContentOn200() throws Exception {
        HttpClient httpClient = mockHttpClient(chatResponse("{\"category\":\"BUG_REPORT\"}"), 200);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        String result = client.chat(
                List.of(OllamaChatMessage.user("App crashed")),
                null,
                OllamaChatOptions.deterministic(50)
        );

        assertEquals("{\"category\":\"BUG_REPORT\"}", result);
        assertEquals(AiCircuitBreaker.State.CLOSED, cb.getState());
        assertEquals(0, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("chat constructs payload with messages, options, schema, and fast generation settings")
    void chatConstructsPayloadCorrectly() throws Exception {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        AtomicReference<HttpRequest> capturedRequest = new AtomicReference<>();
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(chatResponse("{\"priority\":\"HIGH\"}"));

        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenAnswer(invocation -> {
                    HttpRequest req = invocation.getArgument(0);
                    capturedRequest.set(req);

                    var publisher = req.bodyPublisher().orElseThrow();
                    var bodyStream = new ByteArrayOutputStream();

                    publisher.subscribe(new Flow.Subscriber<ByteBuffer>() {
                        @Override
                        public void onSubscribe(Flow.Subscription subscription) {
                            subscription.request(Long.MAX_VALUE);
                        }

                        @Override
                        public void onNext(ByteBuffer buffer) {
                            byte[] bytes = new byte[buffer.remaining()];
                            buffer.get(bytes);
                            bodyStream.write(bytes, 0, bytes.length);
                        }

                        @Override
                        public void onError(Throwable throwable) {
                            throw new RuntimeException(throwable);
                        }

                        @Override
                        public void onComplete() {
                            capturedBody.set(bodyStream.toString(StandardCharsets.UTF_8));
                        }
                    });

                    return response;
                });

        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        var schema = objectMapper.createObjectNode();
        schema.put("type", "object");

        List<OllamaChatMessage> messages = List.of(
                OllamaChatMessage.system("You are a priority classifier"),
                OllamaChatMessage.user("Platform down")
        );

        client.chat(messages, schema, OllamaChatOptions.deterministic(50));

        assertNotNull(capturedRequest.get());
        assertTrue(capturedRequest.get().uri().toString().endsWith("/api/chat"));
        assertEquals("POST", capturedRequest.get().method());

        JsonNode root = objectMapper.readTree(capturedBody.get());
        assertEquals("qwen3:4b", root.path("model").asText());
        assertFalse(root.path("stream").asBoolean());
        assertFalse(root.path("think").asBoolean());
        assertEquals(0, root.path("options").path("temperature").asInt());
        assertEquals(50, root.path("options").path("num_predict").asInt());
        assertEquals("object", root.path("format").path("type").asText());

        JsonNode messagesArr = root.path("messages");
        assertEquals(2, messagesArr.size());
        assertEquals("system", messagesArr.get(0).path("role").asText());
        assertEquals("You are a priority classifier", messagesArr.get(0).path("content").asText());
        assertEquals("user", messagesArr.get(1).path("role").asText());
        assertEquals("Platform down", messagesArr.get(1).path("content").asText());
    }

    // --- Failure Handling and Single Failure Counting Tests ---

    @Test
    @DisplayName("HTTP 500 throws OllamaHttpException and records failure EXACTLY ONCE")
    void http500ThrowsOllamaHttpExceptionAndRecordsSingleFailure() throws Exception {
        HttpClient httpClient = mockHttpClient("{\"error\":\"internal error\"}", 500);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        OllamaHttpException ex = assertThrows(
                OllamaHttpException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertEquals(500, ex.getStatusCode());
        assertTrue(ex.getMessage().contains("Ollama returned HTTP status 500"));
        // Critical: Verify failure count is exactly 1 (no double counting!)
        assertEquals(1, cb.getConsecutiveFailures());
        // Verify semaphore permit safely released back
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("HTTP 404 throws OllamaHttpException and records failure EXACTLY ONCE")
    void http404ThrowsOllamaHttpExceptionAndRecordsSingleFailure() throws Exception {
        HttpClient httpClient = mockHttpClient("{\"error\":\"model not found\"}", 404);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        OllamaHttpException ex = assertThrows(
                OllamaHttpException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertEquals(404, ex.getStatusCode());
        assertEquals(1, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("Network IOException records failure and releases permit")
    void networkIoExceptionRecordsFailureAndReleasesPermit() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new IOException("Connection refused"));

        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertTrue(ex.getMessage().contains("Could not communicate with Ollama"));
        assertEquals(1, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("HttpTimeoutException records failure and releases permit")
    void timeoutExceptionRecordsFailureAndReleasesPermit() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new HttpTimeoutException("Read timed out"));

        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertTrue(ex.getMessage().contains("Could not communicate with Ollama"));
        assertEquals(1, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("Malformed JSON response from Ollama records failure and releases permit")
    void malformedJsonResponseRecordsFailureAndReleasesPermit() throws Exception {
        HttpClient httpClient = mockHttpClient("not-a-valid-json-response", 200);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertTrue(ex.getMessage().contains("Could not parse Ollama response JSON"));
        assertEquals(1, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    // --- Interruption Handling Tests ---

    @Test
    @DisplayName("Interruption during dispatch records failure, restores interrupt flag, and releases permit")
    void interruptionDuringDispatchRecordsFailure() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new InterruptedException("Interrupted in send"));

        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertTrue(ex.getMessage().contains("Ollama request was interrupted"));
        assertTrue(Thread.currentThread().isInterrupted());
        Thread.interrupted(); // Clear interrupt flag

        assertEquals(1, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("Interruption before dispatch does NOT record circuit failure")
    void interruptionBeforeDispatchDoesNotRecordFailure() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        Thread.currentThread().interrupt();

        try {
            IllegalStateException ex = assertThrows(
                    IllegalStateException.class,
                    () -> client.chat(
                            List.of(OllamaChatMessage.user("Test")),
                            null,
                            OllamaChatOptions.deterministic(50)
                    )
            );

            assertTrue(ex.getMessage().contains("interrupted before dispatch"));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // Clear interrupt flag
        }

        // Must NOT increment failure counter
        assertEquals(0, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
        verify(httpClient, never()).send(any(), any());
    }

    // --- Circuit Breaker & Concurrency Integration Tests ---

    @Test
    @DisplayName("Circuit breaker OPEN fails fast with AiCircuitBreakerOpenException without touching permits")
    void circuitBreakerOpenFailsFastWithoutTouchingPermits() throws Exception {
        HttpClient httpClient = mockHttpClient("500 error", 500);
        AiCircuitBreaker cb = new AiCircuitBreaker(1, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        // Trip circuit breaker to OPEN
        assertThrows(OllamaHttpException.class, () ->
                client.chat(List.of(OllamaChatMessage.user("1")), null, OllamaChatOptions.deterministic(50)));

        assertEquals(AiCircuitBreaker.State.OPEN, cb.getState());
        assertEquals(2, limiter.availablePermits());

        // Subsequent call must throw AiCircuitBreakerOpenException immediately
        assertThrows(AiCircuitBreakerOpenException.class, () ->
                client.chat(List.of(OllamaChatMessage.user("2")), null, OllamaChatOptions.deterministic(50)));

        // Semaphore permits must remain completely untouched
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("Concurrency saturation fails fast and does not increment circuit failures")
    void concurrencyLimitSaturationFailsFast() throws Exception {
        CountDownLatch inFlight = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(chatResponse("{\"category\":\"PAYMENT\"}"));

        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenAnswer(invocation -> {
                    inFlight.countDown();
                    release.await(5, TimeUnit.SECONDS);
                    return response;
                });

        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(1);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        Thread thread = new Thread(() -> {
            client.chat(List.of(OllamaChatMessage.user("Payment")), null, OllamaChatOptions.deterministic(50));
        });
        thread.start();

        assertTrue(inFlight.await(5, TimeUnit.SECONDS));
        assertEquals(0, limiter.availablePermits());

        // Second call must fail fast
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> client.chat(List.of(OllamaChatMessage.user("Second")), null, OllamaChatOptions.deterministic(50))
        );
        assertEquals("Ollama classification capacity reached", ex.getMessage());

        // Unblock first thread
        release.countDown();
        thread.join(5000);

        assertEquals(1, limiter.availablePermits());
        assertEquals(0, cb.getConsecutiveFailures());
    }

    @Test
    @DisplayName("HALF_OPEN probe success transitions circuit to CLOSED")
    void halfOpenProbeSuccessClosesCircuit() throws Exception {
        SettableClock clock = new SettableClock(Instant.parse("2026-11-17T10:00:00Z"));
        AiCircuitBreaker cb = new AiCircuitBreaker(1, Duration.ofSeconds(10), clock);
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);

        HttpClient failingClient = mockHttpClient("500", 500);
        DefaultOllamaClient clientFailing = new DefaultOllamaClient(
                "http://localhost:11434", "qwen3:4b", Duration.ofSeconds(5), Duration.ofSeconds(2),
                limiter, cb, objectMapper, failingClient
        );

        assertThrows(OllamaHttpException.class, () ->
                clientFailing.chat(List.of(OllamaChatMessage.user("1")), null, OllamaChatOptions.deterministic(50)));

        assertEquals(AiCircuitBreaker.State.OPEN, cb.getState());

        // Advance clock past cooldown
        clock.advance(Duration.ofSeconds(11));

        HttpClient succeedingClient = mockHttpClient(chatResponse("{\"category\":\"BUG_REPORT\"}"), 200);
        DefaultOllamaClient clientSucceeding = new DefaultOllamaClient(
                "http://localhost:11434", "qwen3:4b", Duration.ofSeconds(5), Duration.ofSeconds(2),
                limiter, cb, objectMapper, succeedingClient
        );

        String result = clientSucceeding.chat(
                List.of(OllamaChatMessage.user("probe")), null, OllamaChatOptions.deterministic(50));

        assertNotNull(result);
        assertEquals(AiCircuitBreaker.State.CLOSED, cb.getState());
        assertEquals(0, cb.getConsecutiveFailures());
        assertFalse(cb.isHalfOpenProbeInFlight());
    }

    @Test
    @DisplayName("HALF_OPEN probe failure trips circuit back to OPEN")
    void halfOpenProbeFailureReopensCircuit() throws Exception {
        SettableClock clock = new SettableClock(Instant.parse("2026-11-17T10:00:00Z"));
        AiCircuitBreaker cb = new AiCircuitBreaker(1, Duration.ofSeconds(10), clock);
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);

        HttpClient failingClient = mockHttpClient("500", 500);
        DefaultOllamaClient client = new DefaultOllamaClient(
                "http://localhost:11434", "qwen3:4b", Duration.ofSeconds(5), Duration.ofSeconds(2),
                limiter, cb, objectMapper, failingClient
        );

        // Trip to OPEN
        assertThrows(OllamaHttpException.class, () ->
                client.chat(List.of(OllamaChatMessage.user("1")), null, OllamaChatOptions.deterministic(50)));

        clock.advance(Duration.ofSeconds(11));

        // Probe fails
        assertThrows(OllamaHttpException.class, () ->
                client.chat(List.of(OllamaChatMessage.user("probe")), null, OllamaChatOptions.deterministic(50)));

        assertEquals(AiCircuitBreaker.State.OPEN, cb.getState());
        assertFalse(cb.isHalfOpenProbeInFlight());
    }

    // --- Health Check Tests ---

    @Test
    @DisplayName("checkHealth returns healthy when model is present in tags list")
    void checkHealthReturnsHealthyWhenModelPresent() throws Exception {
        String tagsResponse = """
                {
                  "models": [
                    {"name": "qwen3:4b", "model": "qwen3:4b"},
                    {"name": "llama3:8b", "model": "llama3:8b"}
                  ]
                }
                """;
        HttpClient httpClient = mockHttpClient(tagsResponse, 200);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        OllamaHealthStatus status = client.checkHealth();

        assertTrue(status.reachable());
        assertTrue(status.modelAvailable());
        assertTrue(status.isHealthy());
        assertEquals("qwen3:4b", status.model());
        assertEquals(2, limiter.availablePermits());
        assertEquals(0, cb.getConsecutiveFailures());
    }

    @Test
    @DisplayName("checkHealth returns modelMissing when Ollama is reachable but configured model is absent")
    void checkHealthReturnsModelMissingWhenModelAbsent() throws Exception {
        String tagsResponse = """
                {
                  "models": [
                    {"name": "mistral:7b", "model": "mistral:7b"}
                  ]
                }
                """;
        HttpClient httpClient = mockHttpClient(tagsResponse, 200);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        OllamaHealthStatus status = client.checkHealth();

        assertTrue(status.reachable());
        assertFalse(status.modelAvailable());
        assertFalse(status.isHealthy());
        assertTrue(status.details().contains("not found"));
    }

    @Test
    @DisplayName("checkHealth returns unreachable on non-200 or connection failure")
    void checkHealthReturnsUnreachableOnFailure() throws Exception {
        HttpClient httpClient = mockHttpClient("503 Service Unavailable", 503);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        OllamaHealthStatus status = client.checkHealth();

        assertFalse(status.reachable());
        assertFalse(status.modelAvailable());
        assertFalse(status.isHealthy());
        assertTrue(status.details().contains("HTTP status 503"));
    }

    @Test
    @DisplayName("checkHealth completely bypasses concurrency limiter and circuit breaker state")
    void checkHealthBypassesLimiterAndCircuitBreaker() throws Exception {
        String tagsResponse = """
                {
                  "models": [{"name": "qwen3:4b"}]
                }
                """;
        HttpClient httpClient = mockHttpClient(tagsResponse, 200);
        AiCircuitBreaker cb = new AiCircuitBreaker(1, Duration.ofSeconds(30), Clock.systemUTC());
        // Trip circuit breaker to OPEN
        cb.tryAcquirePermission().recordFailure();
        assertEquals(AiCircuitBreaker.State.OPEN, cb.getState());

        // Saturate concurrency limiter
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(1);
        limiter.tryAcquire();
        assertEquals(0, limiter.availablePermits());

        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        // checkHealth must still execute and return healthy without throwing exceptions
        OllamaHealthStatus status = client.checkHealth();
        assertTrue(status.isHealthy());

        // Permitted state remains saturated / OPEN
        assertEquals(0, limiter.availablePermits());
        assertEquals(AiCircuitBreaker.State.OPEN, cb.getState());
    }

    // --- CP5-B Gaps: Local Validation and Connect Timeout Tests ---

    @Test
    @DisplayName("Local validation rejects null and empty messages without incrementing failures or leaking permits")
    void localValidationRejectsNullAndEmptyMessages() {
        HttpClient httpClient = mock(HttpClient.class);
        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        assertThrows(IllegalArgumentException.class, () ->
                client.chat(null, null, OllamaChatOptions.deterministic(50)));

        assertThrows(IllegalArgumentException.class, () ->
                client.chat(List.of(), null, OllamaChatOptions.deterministic(50)));

        assertEquals(0, cb.getConsecutiveFailures());
        assertEquals(2, limiter.availablePermits());
    }

    @Test
    @DisplayName("HttpConnectTimeoutException records exactly one failure, releases permit, and does not alter thread interrupt flag")
    void connectTimeoutExceptionRecordsFailureAndReleasesPermit() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new HttpConnectTimeoutException("Connection timed out to Ollama"));

        AiCircuitBreaker cb = new AiCircuitBreaker(3, Duration.ofSeconds(30), Clock.systemUTC());
        OllamaConcurrencyLimiter limiter = new OllamaConcurrencyLimiter(2);
        DefaultOllamaClient client = createClient(httpClient, cb, limiter);

        assertFalse(Thread.currentThread().isInterrupted());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> client.chat(
                        List.of(OllamaChatMessage.user("Test")),
                        null,
                        OllamaChatOptions.deterministic(50)
                )
        );

        assertTrue(ex.getMessage().contains("Could not communicate with Ollama"));
        assertTrue(ex.getCause() instanceof HttpConnectTimeoutException);
        assertFalse(Thread.currentThread().isInterrupted(), "Interrupt flag must not be incorrectly set on connect timeout");
        assertEquals(1, cb.getConsecutiveFailures(), "Must record exactly one failure");
        assertEquals(2, limiter.availablePermits(), "Semaphore permit must be safely released");
    }
}
