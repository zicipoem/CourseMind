package com.coursemind.ai;

/**
 * AI 回答方式的配置。
 *
 * @param mode    auto（本地优先，本地不可用时调用外部 API）、local、external
 * @param baseUrl 外部 API 的 OpenAI 兼容地址，例如 https://api.deepseek.com/v1
 * @param apiKey  外部 API 密钥，仅保存在本机，不返回给前端
 * @param model   外部 API 的模型名
 */
public record AiSettings(String mode, String baseUrl, String apiKey, String model) {

    public static final String MODE_AUTO = "auto";
    public static final String MODE_LOCAL = "local";
    public static final String MODE_EXTERNAL = "external";

    public static AiSettings defaults() {
        return new AiSettings(MODE_AUTO, "", "", "");
    }

    public boolean externalConfigured() {
        return baseUrl != null && !baseUrl.isBlank()
                && apiKey != null && !apiKey.isBlank()
                && model != null && !model.isBlank();
    }

    public boolean externalMode() {
        return MODE_EXTERNAL.equals(mode);
    }

    public boolean localMode() {
        return MODE_LOCAL.equals(mode);
    }
}
