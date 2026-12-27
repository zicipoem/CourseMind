package com.coursemind.document;

/**
 * 文档处理状态机：QUEUED → PARSING → CHUNKING → EMBEDDING → READY，任一步失败转 FAILED。
 */
public enum DocumentStatus {
    QUEUED,
    PARSING,
    CHUNKING,
    EMBEDDING,
    READY,
    FAILED
}
