package com.coursemind.document.ingest;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 按扩展名选择解析器。
 */
@Component
public class ParserRegistry {

    private final List<DocumentParser> parsers;

    public ParserRegistry(List<DocumentParser> parsers) {
        this.parsers = List.copyOf(parsers);
    }

    public DocumentParser forExt(String ext) {
        String normalized = ext == null ? "" : ext.toLowerCase();
        return parsers.stream()
                .filter(parser -> parser.supports(normalized))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNSUPPORTED_FILE_TYPE, "不支持的文档类型: " + ext));
    }
}
