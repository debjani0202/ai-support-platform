package com.supportai.ai.controller;

import com.supportai.ai.TicketCategoryClassifier;
import com.supportai.ai.TicketPriorityClassifier;
import com.supportai.ai.dto.AiHealthResponse;
import com.supportai.ai.service.AiHealthService;
import com.supportai.exception.GlobalExceptionHandler;
import com.supportai.security.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AiController.class)
@Import({ SecurityConfig.class, GlobalExceptionHandler.class })
class AiHealthEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TicketCategoryClassifier categoryClassifier;

    @MockitoBean
    private TicketPriorityClassifier priorityClassifier;

    @MockitoBean
    private AiHealthService aiHealthService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("Anonymous GET /api/ai/health is permitted and returns HTTP 200 when AI is UP")
    void anonymousGetHealthReturns200WhenUp() throws Exception {
        when(aiHealthService.checkHealth()).thenReturn(
                ResponseEntity.ok(AiHealthResponse.up(
                        "qwen3:4b",
                        "CLOSED",
                        "AI classification dependency is operational"
                ))
        );

        mockMvc.perform(get("/api/ai/health").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.reachable").value(true))
                .andExpect(jsonPath("$.modelAvailable").value(true))
                .andExpect(jsonPath("$.model").value("qwen3:4b"))
                .andExpect(jsonPath("$.circuitBreakerState").value("CLOSED"))
                .andExpect(jsonPath("$.details").value("AI classification dependency is operational"));
    }

    @Test
    @DisplayName("Anonymous GET /api/ai/health returns HTTP 503 when AI dependency is DOWN")
    void anonymousGetHealthReturns503WhenDown() throws Exception {
        when(aiHealthService.checkHealth()).thenReturn(
                ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(AiHealthResponse.down(
                        false,
                        false,
                        "qwen3:4b",
                        "OPEN",
                        "AI circuit breaker is OPEN"
                ))
        );

        mockMvc.perform(get("/api/ai/health").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.reachable").value(false))
                .andExpect(jsonPath("$.modelAvailable").value(false))
                .andExpect(jsonPath("$.model").value("qwen3:4b"))
                .andExpect(jsonPath("$.circuitBreakerState").value("OPEN"))
                .andExpect(jsonPath("$.details").value("AI circuit breaker is OPEN"));
    }

    @Test
    @DisplayName("Authenticated GET /api/ai/health is also permitted")
    void authenticatedGetHealthReturns200() throws Exception {
        when(aiHealthService.checkHealth()).thenReturn(
                ResponseEntity.ok(AiHealthResponse.up("qwen3:4b", "CLOSED", "Operational"))
        );

        mockMvc.perform(get("/api/ai/health")
                        .with(jwt().jwt(j -> j.claim("role", "CUSTOMER")))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("Anonymous POST /api/ai/classify remains strictly protected and returns HTTP 401")
    void anonymousClassifyRemainsProtected() throws Exception {
        mockMvc.perform(post("/api/ai/classify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Help\",\"description\":\"Cannot login\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Anonymous POST /api/ai/suggest-priority remains strictly protected and returns HTTP 401")
    void anonymousSuggestPriorityRemainsProtected() throws Exception {
        mockMvc.perform(post("/api/ai/suggest-priority")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Help\",\"description\":\"Cannot login\"}"))
                .andExpect(status().isUnauthorized());
    }
}
