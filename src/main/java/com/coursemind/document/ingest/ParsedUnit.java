package com.coursemind.document.ingest;

import com.coursemind.vector.Locator;

/**
 * 解析得到的最小单元：一页、一张幻灯片或一个段落。
 */
public record ParsedUnit(Locator locator, String text) {
}
