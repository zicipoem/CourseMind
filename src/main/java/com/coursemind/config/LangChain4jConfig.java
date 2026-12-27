package com.coursemind.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaEmbeddingModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * LangChain4j 客户端装配。只连本机 Ollama，不配置任何云端地址。
 */
@Configuration
public class LangChain4jConfig {

    @Bean
    public EmbeddingModel embeddingModel(OllamaProperties properties) {
        return OllamaEmbeddingModel.builder()
                .baseUrl(properties.getBaseUrl())
                .modelName(properties.getEmbeddingModel())
                .timeout(properties.getTimeout())
                .build();
    }

    @Bean
    public ChatModel chatModel(OllamaProperties properties) {
        return OllamaChatModel.builder()
                .baseUrl(properties.getBaseUrl())
                .modelName(properties.getChatModel())
                .timeout(properties.getTimeout())
                .temperature(properties.getTemperature())
                .topP(properties.getTopP())
                .numCtx(properties.getNumCtx())
                .numPredict(properties.getNumPredict())
                .build();
    }

    @Bean
    public StreamingChatModel streamingChatModel(OllamaProperties properties) {
        return OllamaStreamingChatModel.builder()
                .baseUrl(properties.getBaseUrl())
                .modelName(properties.getChatModel())
                .timeout(properties.getTimeout())
                .temperature(properties.getTemperature())
                .topP(properties.getTopP())
                .numCtx(properties.getNumCtx())
                .numPredict(properties.getNumPredict())
                .build();
    }
}
