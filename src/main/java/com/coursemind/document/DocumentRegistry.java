package com.coursemind.document;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 文档注册表：只负责 document 表的读写，不处理文件解析与向量。
 */
public interface DocumentRegistry {

    void insert(DocumentRecord record);

    void updateStatus(String id, DocumentStatus status, int progress, String errorCode, String errorMessage);

    void updateReady(String id, int pageCount, int chunkCount, Instant completedAt, String embeddingModel, int embeddingDim);

    Optional<DocumentRecord> find(String id);

    Optional<DocumentRecord> findBySha(String sha256);

    List<DocumentRecord> findAll();

    void delete(String id);

    int count();
}
