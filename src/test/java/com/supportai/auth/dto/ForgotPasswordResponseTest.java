package com.supportai.auth.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

class ForgotPasswordResponseTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void singleArgumentConstructor_setsMessageAndNullDevResetLink() {
        ForgotPasswordResponse response = new ForgotPasswordResponse("Test message");

        assertEquals("Test message", response.message());
        assertNull(response.devResetLink());
    }

    @Test
    void twoArgumentConstructor_setsMessageAndDevResetLink() {
        ForgotPasswordResponse response = new ForgotPasswordResponse("Test message", "http://localhost:5173/reset-password?token=abc");

        assertEquals("Test message", response.message());
        assertEquals("http://localhost:5173/reset-password?token=abc", response.devResetLink());
    }

    @Test
    void serialization_omitsDevResetLinkWhenNull() {
        ForgotPasswordResponse response = new ForgotPasswordResponse("Test message");
        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"message\":\"Test message\""));
        assertFalse(json.contains("devResetLink"));
    }

    @Test
    void serialization_includesDevResetLinkWhenNonNull() {
        ForgotPasswordResponse response = new ForgotPasswordResponse("Test message", "http://localhost:5173/reset-password?token=abc");
        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"message\":\"Test message\""));
        assertTrue(json.contains("\"devResetLink\":\"http://localhost:5173/reset-password?token=abc\""));
    }
}
