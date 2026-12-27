package com.coursemind.rag.dto;

/**
 * 一次问答的耗时与 token 统计。
 */
public record Usage(long retrievedMs, long firstTokenMs, long totalMs, int tokens) {
}
