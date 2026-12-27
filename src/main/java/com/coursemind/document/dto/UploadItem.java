package com.coursemind.document.dto;

/**
 * 单个文件的上传结果。
 *
 * @param documentId 文档 id；被拒绝时为 null
 * @param filename   原始文件名
 * @param status     QUEUED / READY / REJECTED / FAILED
 * @param duplicate  是否命中已有文档
 * @param error      失败或被拒绝时的原因
 */
public record UploadItem(
        String documentId,
        String filename,
        String status,
        boolean duplicate,
        DocumentError error) {
}
