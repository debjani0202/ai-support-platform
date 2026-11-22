package com.supportai.ai;

import com.supportai.ai.client.DefaultOllamaClient;
import com.supportai.ai.resilience.AiCircuitBreaker;
import com.supportai.ai.service.AiHealthService;
import com.supportai.ticket.entity.TicketCategory;
import com.supportai.ticket.entity.TicketPriority;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Validates the production AI provider configuration:
 * 1. When app.ai.provider=none, Ollama-dependent components are completely excluded from the context.
 * 2. Hybrid and rule-based classifiers remain available and functional.
 * 3. Matching inputs are classified via the rule-based fast path.
 * 4. Unmatched inputs return null without invoking Ollama or making network calls.
 * 5. When app.ai.provider is unset or set to ollama, Ollama components load normally.
 */
class ProductionAiProviderDisabledTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    RuleBasedTicketCategoryClassifier.class,
                    RuleBasedTicketPriorityClassifier.class,
                    HybridTicketCategoryClassifier.class,
                    HybridTicketPriorityClassifier.class,
                    OllamaTicketCategoryClassifier.class,
                    OllamaTicketPriorityClassifier.class,
                    DefaultOllamaClient.class,
                    OllamaConcurrencyLimiter.class,
                    AiCircuitBreaker.class,
                    AiHealthService.class
            )
            .withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    @DisplayName("When app.ai.provider=none, Ollama beans are absent and hybrid classifiers work in rule-only mode")
    void providerNone_excludesOllamaBeansAndUsesRuleOnlyMode() {
        contextRunner
                .withPropertyValues("app.ai.provider=none")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    // Verify all Ollama-dependent components are excluded
                    assertThat(context).doesNotHaveBean(DefaultOllamaClient.class);
                    assertThat(context).doesNotHaveBean(OllamaTicketCategoryClassifier.class);
                    assertThat(context).doesNotHaveBean(OllamaTicketPriorityClassifier.class);
                    assertThat(context).doesNotHaveBean(OllamaConcurrencyLimiter.class);
                    assertThat(context).doesNotHaveBean(AiCircuitBreaker.class);
                    assertThat(context).doesNotHaveBean(AiHealthService.class);

                    // Verify hybrid and rule-based classifiers are present
                    assertThat(context).hasSingleBean(HybridTicketCategoryClassifier.class);
                    assertThat(context).hasSingleBean(HybridTicketPriorityClassifier.class);
                    assertThat(context).hasSingleBean(RuleBasedTicketCategoryClassifier.class);
                    assertThat(context).hasSingleBean(RuleBasedTicketPriorityClassifier.class);

                    // Verify category classification
                    TicketCategoryClassifier categoryClassifier =
                            context.getBean(TicketCategoryClassifier.class);

                    // Rule-based match works immediately
                    TicketCategory matchedCategory =
                            categoryClassifier.classify("Cannot log in", "My account is locked.");
                    assertThat(matchedCategory).isEqualTo(TicketCategory.ACCOUNT_ACCESS);

                    // Unmatched returns null without attempting network calls
                    TicketCategory unmatchedCategory =
                            categoryClassifier.classify("Custom query", "Some vague question not matching rules.");
                    assertThat(unmatchedCategory).isNull();

                    // Verify priority classification
                    TicketPriorityClassifier priorityClassifier =
                            context.getBean(TicketPriorityClassifier.class);

                    // Rule-based priority match works immediately
                    TicketPriority matchedPriority =
                            priorityClassifier.classifyPriority("Production is down", "The entire system is down.");
                    assertThat(matchedPriority).isEqualTo(TicketPriority.URGENT);

                    // Unmatched returns null without attempting network calls
                    TicketPriority unmatchedPriority =
                            priorityClassifier.classifyPriority("General discussion", "Let us discuss project plans.");
                    assertThat(unmatchedPriority).isNull();
                });
    }

    @Test
    @DisplayName("When app.ai.provider is unset, Ollama beans load by default (matchIfMissing=true)")
    void defaultProvider_loadsOllamaBeans() {
        contextRunner
                .withPropertyValues(
                        "app.ai.ollama.base-url=http://localhost:11434",
                        "app.ai.ollama.model=qwen3:4b"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(DefaultOllamaClient.class);
                    assertThat(context).hasSingleBean(OllamaTicketCategoryClassifier.class);
                    assertThat(context).hasSingleBean(OllamaTicketPriorityClassifier.class);
                    assertThat(context).hasSingleBean(OllamaConcurrencyLimiter.class);
                    assertThat(context).hasSingleBean(AiCircuitBreaker.class);
                    assertThat(context).hasSingleBean(AiHealthService.class);
                });
    }

    @Test
    @DisplayName("When app.ai.provider=ollama, Ollama beans load explicitly")
    void providerOllama_loadsOllamaBeans() {
        contextRunner
                .withPropertyValues(
                        "app.ai.provider=ollama",
                        "app.ai.ollama.base-url=http://localhost:11434",
                        "app.ai.ollama.model=qwen3:4b"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(DefaultOllamaClient.class);
                    assertThat(context).hasSingleBean(OllamaTicketCategoryClassifier.class);
                    assertThat(context).hasSingleBean(OllamaTicketPriorityClassifier.class);
                    assertThat(context).hasSingleBean(OllamaConcurrencyLimiter.class);
                    assertThat(context).hasSingleBean(AiCircuitBreaker.class);
                    assertThat(context).hasSingleBean(AiHealthService.class);
                });
    }
}
