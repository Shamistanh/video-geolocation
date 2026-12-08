package com.example.geolocation.config;

import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.anthropic.api.AnthropicApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Only active with spring.ai.model.chat=anthropic.
 * <p>
 * Spring AI's auto-configured Anthropic model always sends a default temperature (0.8),
 * which current Claude models (e.g. claude-opus-5-5) reject. This bean replaces the
 * auto-configured one and simply leaves temperature out of the request.
 */
@Configuration
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "anthropic")
public class AnthropicConfig {

    @Bean
    AnthropicChatModel anthropicChatModel(@Value("${spring.ai.anthropic.api-key}") String apiKey,
                                          @Value("${spring.ai.anthropic.chat.options.model}") String model,
                                          @Value("${spring.ai.anthropic.chat.options.max-tokens}") int maxTokens) {
        return AnthropicChatModel.builder()
                .anthropicApi(AnthropicApi.builder().apiKey(apiKey).build())
                .defaultOptions(AnthropicChatOptions.builder().model(model).maxTokens(maxTokens).build())
                .build();
    }
}
