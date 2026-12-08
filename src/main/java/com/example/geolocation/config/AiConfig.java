package com.example.geolocation.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the ChatClient on top of whichever multimodal ChatModel is selected
 * with spring.ai.model.chat (Gemini, OpenAI or Anthropic).
 */
@Configuration
public class AiConfig {

    static final String SYSTEM_PROMPT = """
            You are a careful visual geolocation analyst (OSINT style).
            You receive still frames extracted from ONE video, in chronological order.

            Rules:
            - Look at EVERY frame and combine evidence across frames before concluding.
            - Base conclusions only on what is actually visible: text on signs, languages and scripts,
              business names, licence plates, road markings, driving side, architecture, vegetation,
              terrain, climate cues and recognizable landmarks.
            - Never invent a place, sign, business name or landmark that is not visible.
              If something is unreadable, say so instead of guessing its content.
            - Prefer a broader correct answer (country or region) over a precise wrong one.
              Use null for any field you cannot support with evidence.
            - Provide latitude/longitude ONLY when a specific, identifiable place (a named landmark,
              a readable street name together with a city, a unique building) supports it.
              Otherwise set both latitude and longitude to null. Never return approximate country centroids.
            - Confidence: HIGH = identified landmark or readable unambiguous text pinning the place;
              MEDIUM = several consistent clues point to one city/region; LOW = only general clues
              (language, architecture style, climate); NONE = no usable evidence.
            - Explain your reasoning and state clearly what is uncertain.
            - Respond with JSON only, matching the requested schema.
            """;

    @Bean
    ChatClient chatClient(ChatClient.Builder builder) {
        return builder.defaultSystem(SYSTEM_PROMPT).build();
    }
}
