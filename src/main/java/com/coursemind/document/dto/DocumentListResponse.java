package com.coursemind.document.dto;

import java.util.List;

/**
 * 文档列表响应。
 */
public record DocumentListResponse(List<DocumentView> items, int total, int totalChunks) {
}
