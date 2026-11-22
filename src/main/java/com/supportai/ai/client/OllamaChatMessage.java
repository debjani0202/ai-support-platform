package com.supportai.ai.client;

/**
 * Reusable representation of an Ollama chat message.
 */
public record OllamaChatMessage(String role, String content) {

    public static OllamaChatMessage system(String content) {
        return new OllamaChatMessage("system", content);
    }

    public static OllamaChatMessage user(String content) {
        return new OllamaChatMessage("user", content);
    }

    public static OllamaChatMessage assistant(String content) {
        return new OllamaChatMessage("assistant", content);
    }
}
