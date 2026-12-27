package com.coursemind.document.chunk;

import com.coursemind.vector.Locator;

/**
 * 一个可检索片段：文本 + 原文位置 + 序号。
 */
public record Chunk(Locator locator, String text, int index) {
}
