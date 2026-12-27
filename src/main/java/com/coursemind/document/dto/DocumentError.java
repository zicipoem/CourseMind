package com.coursemind.document.dto;

/**
 * 单项错误信息，用于上传结果与文档列表。
 */
public record DocumentError(String code, String message) {
}
