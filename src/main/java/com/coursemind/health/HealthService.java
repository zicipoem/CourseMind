package com.coursemind.health;

import com.coursemind.ai.AiSettings;
import com.coursemind.ai.AiSettingsService;
import com.coursemind.config.OllamaProperties;
import com.coursemind.config.WarmupService;
import com.coursemind.document.DocumentRegistry;
import com.coursemind.document.ReindexService;
import com.coursemind.vector.VectorStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 健康检查：Ollama 是否可达、两个模型是否存在、索引是否兼容、预热与重建状态。
 */
@Service
public class HealthService {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final OllamaProperties properties;
    private final DocumentRegistry registry;
    private final VectorStore vectorStore;
    private final WarmupService warmupService;
    private final ReindexService reindexService;
    private final AiSettingsService aiSettingsService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HealthService(OllamaProperties properties, DocumentRegistry registry, VectorStore vectorStore,
                         WarmupService warmupService, ReindexService reindexService,
                         AiSettingsService aiSettingsService, ObjectMapper objectMapper) {
        this.properties = properties;
        this.registry = registry;
        this.vectorStore = vectorStore;
        this.warmupService = warmupService;
        this.reindexService = reindexService;
        this.aiSettingsService = aiSettingsService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    public Map<String, Object> health() {
        boolean reachable = false;
        String version = null;
        Set<String> models = new LinkedHashSet<>();
        try {
            version = getJson("/api/version").path("version").asText(null);
            JsonNode tags = getJson("/api/tags");
            for (JsonNode model : tags.path("models")) {
                String name = model.path("name").asText("");
                if (!name.isBlank()) {
                    models.add(name);
                }
            }
            reachable = true;
        } catch (Exception e) {
            // Ollama 未启动或不可达
        }

        boolean chatReady = matches(models, properties.getChatModel());
        boolean embeddingReady = matches(models, properties.getEmbeddingModel());
        boolean compatible = vectorStore.isCompatible();

        String status;
        if (!reachable) {
            status = "DOWN";
        } else if (!chatReady || !embeddingReady || !compatible) {
            status = "DEGRADED";
        } else {
            status = "UP";
        }

        Map<String, Object> ollama = new LinkedHashMap<>();
        ollama.put("reachable", reachable);
        ollama.put("version", version);
        ollama.put("chatModel", properties.getChatModel());
        ollama.put("chatModelReady", chatReady);
        ollama.put("embeddingModel", properties.getEmbeddingModel());
        ollama.put("embeddingModelReady", embeddingReady);

        Map<String, Object> index = new LinkedHashMap<>();
        index.put("documents", registry.count());
        index.put("chunks", vectorStore.size());
        index.put("compatible", compatible);

        Map<String, Object> warmup = new LinkedHashMap<>();
        warmup.put("done", warmupService.isDone());
        warmup.put("embeddingMs", warmupService.embeddingMs());
        warmup.put("chatMs", warmupService.chatMs());

        Map<String, Object> reindex = new LinkedHashMap<>();
        reindex.put("running", reindexService.isRunning());
        reindex.put("done", reindexService.done());
        reindex.put("total", reindexService.total());

        AiSettings settings = aiSettingsService.current();
        Map<String, Object> ai = new LinkedHashMap<>();
        ai.put("mode", settings.mode());
        ai.put("externalConfigured", settings.externalConfigured());
        ai.put("externalModel", settings.model());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        body.put("ollama", ollama);
        body.put("index", index);
        body.put("warmup", warmup);
        body.put("reindex", reindex);
        body.put("ai", ai);
        return body;
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(properties.getBaseUrl() + path))
                .timeout(TIMEOUT)
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return objectMapper.readTree(response.body());
    }

    private boolean matches(Set<String> names, String model) {
        if (model == null) {
            return false;
        }
        if (names.contains(model)) {
            return true;
        }
        return !model.contains(":") && names.contains(model + ":latest");
    }
}
