package com.supportai.ai.client;

/**
 * Exception thrown when Ollama responds with a non-2xx HTTP status code.
 * Extends {@link IllegalStateException} to maintain backward compatibility with
 * existing callers and error handlers.
 */
public class OllamaHttpException extends IllegalStateException {

    private final int statusCode;
    private final String responseBody;

    public OllamaHttpException(int statusCode, String message) {
        this(statusCode, message, null);
    }

    public OllamaHttpException(int statusCode, String message, String responseBody) {
        super(message);
        this.statusCode = statusCode;
        this.responseBody = responseBody;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getResponseBody() {
        return responseBody;
    }
}
