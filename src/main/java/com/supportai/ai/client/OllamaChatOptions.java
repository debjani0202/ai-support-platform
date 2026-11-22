package com.supportai.ai.client;

/**
 * Generation options for Ollama chat requests (num_predict, temperature, etc.).
 */
public record OllamaChatOptions(int numPredict, double temperature) {

    public OllamaChatOptions {
        if (numPredict <= 0) {
            throw new IllegalArgumentException("numPredict must be positive, got: " + numPredict);
        }
        if (temperature < 0.0) {
            throw new IllegalArgumentException("temperature must be non-negative, got: " + temperature);
        }
    }

    public static OllamaChatOptions deterministic(int numPredict) {
        return new OllamaChatOptions(numPredict, 0.0);
    }

    public static OllamaChatOptions of(int numPredict, double temperature) {
        return new OllamaChatOptions(numPredict, temperature);
    }
}
