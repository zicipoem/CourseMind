package com.coursemind.document.dto;

import java.util.List;

/**
 * 多文件上传结果。
 */
public record UploadResponse(List<UploadItem> items) {
}
