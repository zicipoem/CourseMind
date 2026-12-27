package com.coursemind.document.ingest;

import java.util.List;

/**
 * 一份文档的解析结果，按原文顺序保存单元列表。
 */
public record ParsedDocument(List<ParsedUnit> units) {

    public ParsedDocument {
        units = List.copyOf(units);
    }

    public boolean isEmpty() {
        return units.isEmpty();
    }

    /**
     * 按换行拼接全部单元文本，主要用于空内容判断与日志。
     */
    public String joinedText() {
        StringBuilder sb = new StringBuilder();
        for (ParsedUnit unit : units) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(unit.text());
        }
        return sb.toString();
    }
}
