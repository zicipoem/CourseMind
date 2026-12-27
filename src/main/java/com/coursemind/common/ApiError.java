package com.coursemind.common;

/**
 * 统一错误响应体。
 */
public record ApiError(String code, String message, String hint, String requestId) {
}
