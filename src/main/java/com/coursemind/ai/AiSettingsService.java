package com.coursemind.ai;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 外部 API 配置的读写。配置保存在 data/ai-settings.json，属于本机文件（data/ 已被 gitignore）。
 * <p>API Key 只保存在后端；返回给前端的视图只带掩码。</p>
 */
@Service
public class AiSettingsService {

    private static final Logger log = LoggerFactory.getLogger(AiSettingsService.class);
    private static final Set<String> MODES = Set.of(
            AiSettings.MODE_AUTO, AiSettings.MODE_LOCAL, AiSettings.MODE_EXTERNAL);
    private static final String FILE_NAME = "ai-settings.json";

    private final ObjectMapper objectMapper;
    private final Path file;
    private volatile AiSettings current = AiSettings.defaults();

    public AiSettingsService(AppProperties appProperties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.file = appProperties.ensureDataDir().resolve(FILE_NAME);
        load();
    }

    public AiSettings current() {
        return current;
    }

    /**
     * 保存设置。apiKey 为空表示保留已保存的密钥。
     */
    public synchronized AiSettings update(String mode, String baseUrl, String model, String apiKey) {
        AiSettings previous = current;
        String normalizedMode = normalizeMode(mode);
        String normalizedBaseUrl = normalizeBaseUrl(baseUrl);
        String normalizedModel = limit(trimToEmpty(model), 120, "模型名不能超过 120 个字符");
        String normalizedKey = apiKey == null || apiKey.isBlank()
                ? previous.apiKey()
                : limit(apiKey.trim(), 500, "API Key 过长");
        AiSettings next = new AiSettings(normalizedMode, normalizedBaseUrl, normalizedKey, normalizedModel);
        if (next.externalMode() && !next.externalConfigured()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "使用外部 API 前，需要先填写接口地址、API Key 和模型名");
        }
        persist(next);
        current = next;
        return next;
    }

    public synchronized void clearApiKey() {
        AiSettings previous = current;
        AiSettings next = new AiSettings(previous.mode(), previous.baseUrl(), "", previous.model());
        persist(next);
        current = next;
    }

    /**
     * 前端可见的设置：不包含完整 API Key。
     */
    public Map<String, Object> view() {
        AiSettings settings = current;
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("mode", settings.mode());
        view.put("baseUrl", settings.baseUrl());
        view.put("model", settings.model());
        view.put("hasApiKey", !settings.apiKey().isBlank());
        view.put("apiKeyMasked", mask(settings.apiKey()));
        view.put("configured", settings.externalConfigured());
        return view;
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            AiSettings loaded = objectMapper.readValue(file.toFile(), AiSettings.class);
            String mode = loaded.mode() == null ? AiSettings.MODE_AUTO : loaded.mode().toLowerCase(Locale.ROOT);
            if (!MODES.contains(mode)) {
                mode = AiSettings.MODE_AUTO;
            }
            current = new AiSettings(mode,
                    loaded.baseUrl() == null ? "" : loaded.baseUrl(),
                    loaded.apiKey() == null ? "" : loaded.apiKey(),
                    loaded.model() == null ? "" : loaded.model());
        } catch (IOException | RuntimeException e) {
            log.warn("读取 AI 配置失败，使用默认配置: {}", e.getMessage());
        }
    }

    private void persist(AiSettings settings) {
        try {
            byte[] content = objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(settings)
                    .getBytes(StandardCharsets.UTF_8);
            Path temp = file.resolveSibling(FILE_NAME + ".tmp");
            Files.write(temp, content);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存 AI 配置失败，请检查 data 目录是否可写");
        }
    }

    private String normalizeMode(String mode) {
        String value = mode == null || mode.isBlank() ? AiSettings.MODE_AUTO : mode.trim().toLowerCase(Locale.ROOT);
        if (!MODES.contains(value)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "回答方式只能是 auto、local 或 external");
        }
        return value;
    }

    private String normalizeBaseUrl(String baseUrl) {
        String value = trimToEmpty(baseUrl);
        if (value.isEmpty()) {
            return "";
        }
        if (value.length() > 500) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "接口地址不能超过 500 个字符");
        }
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((!scheme.equals("http") && !scheme.equals("https")) || uri.getHost() == null) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST,
                        "接口地址应为 http:// 或 https:// 开头的完整地址");
            }
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "接口地址格式不正确");
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String limit(String value, int max, String message) {
        if (value.length() > max) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, message);
        }
        return value;
    }

    private String mask(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return "";
        }
        if (apiKey.length() <= 4) {
            return "****";
        }
        return "****" + apiKey.substring(apiKey.length() - 4);
    }
}
