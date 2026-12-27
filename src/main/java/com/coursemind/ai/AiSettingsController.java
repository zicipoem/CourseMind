package com.coursemind.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 网页上的 AI 配置：读取（密钥脱敏）、保存、清除密钥、测试连接。
 */
@RestController
@RequestMapping("/api/ai")
public class AiSettingsController {

    private final AiSettingsService settingsService;
    private final ExternalChatClient externalChatClient;

    public AiSettingsController(AiSettingsService settingsService, ExternalChatClient externalChatClient) {
        this.settingsService = settingsService;
        this.externalChatClient = externalChatClient;
    }

    @GetMapping("/settings")
    public Map<String, Object> get() {
        return settingsService.view();
    }

    @PutMapping("/settings")
    public Map<String, Object> save(@RequestBody AiSettingsRequest request) {
        settingsService.update(request.mode(), request.baseUrl(), request.model(), request.apiKey());
        return settingsService.view();
    }

    @DeleteMapping("/settings/key")
    public Map<String, Object> clearKey() {
        settingsService.clearApiKey();
        return settingsService.view();
    }

    @PostMapping("/test")
    public Map<String, Object> test(@RequestBody AiSettingsRequest request) {
        AiSettings current = settingsService.current();
        String baseUrl = firstNonBlank(request.baseUrl(), current.baseUrl());
        String model = firstNonBlank(request.model(), current.model());
        String apiKey = firstNonBlank(request.apiKey(), current.apiKey());
        AiSettings probe = new AiSettings(AiSettings.MODE_EXTERNAL, baseUrl, apiKey, model);
        Map<String, Object> result = new LinkedHashMap<>();
        long start = System.nanoTime();
        if (!probe.externalConfigured()) {
            result.put("ok", false);
            result.put("message", "请先填写接口地址、API Key 和模型名");
            result.put("latencyMs", 0);
            return result;
        }
        try {
            String reply = externalChatClient.ping(probe);
            result.put("ok", true);
            result.put("message", "连接成功");
            result.put("reply", reply);
        } catch (RuntimeException e) {
            result.put("ok", false);
            result.put("message", e.getMessage() == null ? "连接失败" : e.getMessage());
        }
        result.put("latencyMs", Math.max(1, (System.nanoTime() - start) / 1_000_000));
        return result;
    }

    private String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first.trim() : (fallback == null ? "" : fallback);
    }

    /**
     * 保存/测试请求。apiKey 为空表示使用已保存的密钥。
     */
    public record AiSettingsRequest(String mode, String baseUrl, String model, String apiKey) {
    }
}
