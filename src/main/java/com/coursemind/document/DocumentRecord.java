package com.coursemind.document;

import java.time.Instant;

/**
 * 文档元数据。对应 document 表一行。
 *
 * @param id            文档 id，形如 doc_xxx
 * @param filename      原始文件名
 * @param ext           小写扩展名
 * @param sizeBytes     文件字节数
 * @param sha256        内容哈希，用于去重
 * @param pageCount     页数 / 幻灯片数，段落型文档为段落数
 * @param chunkCount    切片数量
 * @param status        处理状态
 * @param progress      0-100
 * @param errorCode     失败时的错误码
 * @param errorMessage  失败原因
 * @param uploadedAt    上传时间
 * @param completedAt   完成时间
 * @param storedFile    相对 data 目录的原始文件路径
 * @param embeddingModel 生成向量时使用的模型
 * @param embeddingDim  向量维度
 */
public record DocumentRecord(
        String id,
        String filename,
        String ext,
        long sizeBytes,
        String sha256,
        int pageCount,
        int chunkCount,
        DocumentStatus status,
        int progress,
        String errorCode,
        String errorMessage,
        Instant uploadedAt,
        Instant completedAt,
        String storedFile,
        String embeddingModel,
        int embeddingDim) {
}
