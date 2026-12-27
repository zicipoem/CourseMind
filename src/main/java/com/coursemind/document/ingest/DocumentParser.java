package com.coursemind.document.ingest;

import java.nio.file.Path;

/**
 * 文档解析器。实现类通过 {@link #supports(String)} 声明自己能处理的扩展名。
 */
public interface DocumentParser {

    /**
     * @param ext 小写、不带点的扩展名
     */
    boolean supports(String ext);

    /**
     * 解析文件为带定位信息的文本单元。
     */
    ParsedDocument parse(Path file);
}
