package com.supportai.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ForgotPasswordResponse(
        String message,
        String devResetLink
) {
    public ForgotPasswordResponse(String message) {
        this(message, null);
    }
}
