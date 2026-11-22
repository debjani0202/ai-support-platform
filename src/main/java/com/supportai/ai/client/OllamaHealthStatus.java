package com.supportai.ai.client;

/**
 * Health status representation of the upstream Ollama service and configured model.
 */
public record OllamaHealthStatus(
        boolean reachable,
        boolean modelAvailable,
        String model,
        String details
) {

    public boolean isHealthy() {
        return reachable && modelAvailable;
    }

    public static OllamaHealthStatus healthy(String model) {
        return new OllamaHealthStatus(true, true, model, "Ollama service and model available");
    }

    public static OllamaHealthStatus modelMissing(String model, String details) {
        return new OllamaHealthStatus(true, false, model, details);
    }

    public static OllamaHealthStatus unreachable(String model, String details) {
        return new OllamaHealthStatus(false, false, model, details);
    }
}
