package com.coursemind.vector;

/**
 * 一个已向量化的片段。
 */
public record Segment(
        String id,
        String documentId,
        int chunkIndex,
        Locator locator,
        String text,
        float[] vector) {
}
