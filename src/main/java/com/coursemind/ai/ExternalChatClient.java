package com.coursemind.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

/**
 * 外部 OpenAI 兼容聊天接口客户端。
 * <p>只负责“把消息发给聊天接口并取回文本”，检索与上下文仍由本项目完成；
 * 地址、模型名和密钥都来自网页保存的本机配置，不写死在代码里。</p>
 */
@Service
public class ExternalChatClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);
    private static final int DEFAULT_MAX_TOKENS = 384;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public ExternalChatClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * 同步回答。
     */
    public Result chat(AiSettings settings, List<ChatMessage> messages) {
        return request(settings, messages, false, DEFAULT_MAX_TOKENS, null);
    }

    /**
     * 流式回答：每收到一段文本调用一次 onToken，全部完成后返回完整结果。
     */
    public Result stream(AiSettings settings, List<ChatMessage> messages, Consumer<String> onToken) {
        return request(settings, messages, true, DEFAULT_MAX_TOKENS, onToken);
    }

    /**
     * 测试连接：发一条很短的消息，确认地址、密钥与模型名可用。
     */
    public String ping(AiSettings settings) {
        Result result = request(settings, List.of(new UserMessage("请只回复：OK")), false, 8, null);
        String text = result.text() == null ? "" : result.text().trim();
        return text.length() > 60 ? text.substring(0, 60) : text;
    }

    private Result request(AiSettings settings, List<ChatMessage> messages, boolean streaming,
                           int maxTokens, Consumer<String> onToken) {
        validate(settings);
        URI uri = endpoint(settings.baseUrl());
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", settings.model());
        body.put("stream", streaming);
        body.put("temperature", 0.2);
        body.put("top_p", 0.9);
        body.put("max_tokens", maxTokens);
        ArrayNode array = body.putArray("messages");
        for (ChatMessage message : messages) {
            String role = roleOf(message);
            String text = textOf(message);
            if (role == null || text == null || text.isEmpty()) {
                continue;
            }
            ObjectNode item = array.addObject();
            item.put("role", role);
            item.put("content", text);
        }
        if (array.isEmpty()) {
            throw new ExternalAiException("没有可发送给外部 API 的消息");
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", streaming ? "text/event-stream" : "application/json")
                .header("Authorization", "Bearer " + settings.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(write(body), StandardCharsets.UTF_8));
        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new ExternalAiException("无法连接外部 API：" + brief(e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalAiException("外部 API 调用被中断");
        }

        try (InputStream input = response.body()) {
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String detail = errorDetail(input);
                throw new ExternalAiException("外部 API 返回 HTTP " + response.statusCode()
                        + (detail.isBlank() ? "" : "：" + detail));
            }
            return streaming ? readStream(input, onToken) : readSync(input);
        } catch (IOException e) {
            throw new ExternalAiException("读取外部 API 响应失败：" + brief(e.getMessage()));
        }
    }

    private Result readSync(InputStream input) throws IOException {
        JsonNode root = objectMapper.readTree(input);
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        String text = content.isTextual() ? content.asText() : "";
        int tokens = root.path("usage").path("total_tokens").asInt(0);
        return new Result(text, tokens);
    }

    private Result readStream(InputStream input, Consumer<String> onToken) throws IOException {
        StringBuilder answer = new StringBuilder();
        int tokens = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty()) {
                    continue;
                }
                if ("[DONE]".equals(data)) {
                    break;
                }
                JsonNode frame;
                try {
                    frame = objectMapper.readTree(data);
                } catch (IOException ignored) {
                    continue;
                }
                JsonNode error = frame.path("error");
                if (!error.isMissingNode() && !error.isNull()) {
                    throw new ExternalAiException("外部 API 返回错误：" + brief(error.path("message").asText(error.toString())));
                }
                JsonNode choices = frame.path("choices");
                if (choices.isArray() && !choices.isEmpty()) {
                    JsonNode content = choices.path(0).path("delta").path("content");
                    if (content.isTextual() && !content.asText().isEmpty()) {
                        String token = content.asText();
                        answer.append(token);
                        if (onToken != null) {
                            onToken.accept(token);
                        }
                    }
                }
                JsonNode usage = frame.path("usage");
                if (usage.isObject()) {
                    int total = usage.path("total_tokens").asInt(0);
                    if (total > 0) {
                        tokens = total;
                    }
                }
            }
        }
        return new Result(answer.toString(), tokens);
    }

    private String errorDetail(InputStream input) {
        try {
            String raw = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            if (raw.isBlank()) {
                return "";
            }
            try {
                JsonNode root = objectMapper.readTree(raw);
                JsonNode error = root.path("error");
                if (error.isObject()) {
                    String message = error.path("message").asText("");
                    if (!message.isBlank()) {
                        return brief(message);
                    }
                }
                if (root.path("message").isTextual()) {
                    return brief(root.path("message").asText());
                }
            } catch (IOException ignored) {
                // 非 JSON 错误体，直接截断返回
            }
            return brief(raw);
        } catch (IOException e) {
            return "";
        }
    }

    private void validate(AiSettings settings) {
        if (settings == null || !settings.externalConfigured()) {
            throw new ExternalAiException("外部 API 尚未配置完整");
        }
    }

    private URI endpoint(String baseUrl) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (!base.endsWith("/chat/completions")) {
            base = base + "/chat/completions";
        }
        try {
            URI uri = URI.create(base);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
            if ((!scheme.equals("http") && !scheme.equals("https")) || uri.getHost() == null) {
                throw new ExternalAiException("接口地址应为 http:// 或 https:// 开头的完整地址");
            }
            return uri;
        } catch (IllegalArgumentException e) {
            throw new ExternalAiException("接口地址格式不正确");
        }
    }

    private String roleOf(ChatMessage message) {
        if (message instanceof SystemMessage) {
            return "system";
        }
        if (message instanceof UserMessage) {
            return "user";
        }
        if (message instanceof AiMessage) {
            return "assistant";
        }
        return null;
    }

    private String textOf(ChatMessage message) {
        if (message instanceof SystemMessage system) {
            return system.text();
        }
        if (message instanceof UserMessage user) {
            return user.hasSingleText() ? user.singleText() : "";
        }
        if (message instanceof AiMessage ai) {
            return ai.text();
        }
        return "";
    }

    private String write(ObjectNode body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (IOException e) {
            throw new ExternalAiException("构造外部 API 请求失败");
        }
    }

    private String brief(String value) {
        if (value == null) {
            return "";
        }
        String text = value.replaceAll("\\s+", " ").trim();
        return text.length() > 200 ? text.substring(0, 200) + "…" : text;
    }

    public record Result(String text, int tokens) {
    }

    /**
     * 外部 API 调用失败（网络、鉴权、限流、响应格式等）。
     */
    public static class ExternalAiException extends RuntimeException {
        public ExternalAiException(String message) {
            super(message);
        }
    }
}
