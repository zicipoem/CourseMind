package com.coursemind.document.dto;

import java.time.Instant;

/**
 * 文档列表项。
 */
public record DocumentView(
        String id,
        String filename,
        String ext,
        long sizeBytes,
        int pageCount,
        int chunkCount,
        String status,
        int progress,
        Instant uploadedAt,
        DocumentError error) {
}
