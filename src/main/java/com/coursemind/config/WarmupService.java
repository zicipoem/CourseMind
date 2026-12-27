package com.coursemind.config;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import java.util.List;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * 启动预热：提前加载嵌入模型与对话模型，避免答辩时第一个问题等十几秒。
 * <p>预热失败只记日志，不影响服务启动。</p>
 */
@Service
public class WarmupService {

    private static final Logger log = LoggerFactory.getLogger(WarmupService.class);

    private final EmbeddingModel embeddingModel;
    private final OllamaProperties properties;
    private final Executor executor;
    private volatile boolean done;
    private volatile long embeddingMs;
    private volatile long chatMs;

    public WarmupService(EmbeddingModel embeddingModel, OllamaProperties properties,
                         @Qualifier("streamExecutor") Executor executor) {
        this.embeddingModel = embeddingModel;
        this.properties = properties;
        this.executor = executor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        executor.execute(this::run);
    }

    private void run() {
        long start = System.currentTimeMillis();
        try {
            long e0 = System.currentTimeMillis();
            embeddingModel.embed("预热");
            embeddingMs = System.currentTimeMillis() - e0;
        } catch (RuntimeException e) {
            log.warn("嵌入模型预热失败: {}", e.getMessage());
        }
        try {
            long c0 = System.currentTimeMillis();
            ChatModel warmupModel = OllamaChatModel.builder()
                    .baseUrl(properties.getBaseUrl())
                    .modelName(properties.getChatModel())
                    .timeout(properties.getTimeout())
                    .temperature(0.0)
                    .numCtx(properties.getNumCtx())
                    .numPredict(1)
                    .build();
            warmupModel.chat(List.of(UserMessage.from("回复一个字：好")));
            chatMs = System.currentTimeMillis() - c0;
        } catch (RuntimeException e) {
            log.warn("对话模型预热失败: {}", e.getMessage());
        }
        done = true;
        log.info("预热完成 embedding={}ms chat={}ms total={}ms",
                embeddingMs, chatMs, System.currentTimeMillis() - start);
    }

    public boolean isDone() {
        return done;
    }

    public long embeddingMs() {
        return embeddingMs;
    }

    public long chatMs() {
        return chatMs;
    }
}
