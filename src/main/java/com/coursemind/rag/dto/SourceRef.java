package com.coursemind.rag.dto;

import com.coursemind.vector.Locator;

/**
 * 答案引用的原文位置。
 */
public record SourceRef(
        int index,
        String documentId,
        String filename,
        Locator locator,
        int chunkIndex,
        String snippet,
        double score) {
}
