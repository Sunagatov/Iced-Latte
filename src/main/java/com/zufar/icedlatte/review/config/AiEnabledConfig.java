package com.zufar.icedlatte.review.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.zufar.icedlatte.review.service.ai.moderation.ReviewAiService;

import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;

@Configuration
@EnableConfigurationProperties(AiUsageProperties.class)
@ConditionalOnProperty(name = "ai.enabled", havingValue = "true")
class AiEnabledConfig {

    @Bean
    OpenAiChatModel openAiChatModel(
            @Value("${ai.api-key}") String apiKey,
            @Value("${ai.base-url}") String baseUrl,
            @Value("${ai.model-name}") String modelName,
            AiUsageProperties usage) {
        var builder = OpenAiChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(modelName)
                .maxCompletionTokens(usage.maxOutputTokens())
                .maxRetries(0)
                .timeout(Duration.ofSeconds(20));
        if (modelName.startsWith("gpt-6")) {
            builder.reasoningEffort("none");
        } else {
            builder.temperature(0.0);
        }
        return builder.build();
    }

    @Bean
    ReviewAiService reviewAiService(OpenAiChatModel model) {
        return AiServices.builder(ReviewAiService.class).chatModel(model).build();
    }
}
