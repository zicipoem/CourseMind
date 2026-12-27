package com.coursemind.vector;

/**
 * 检索命中结果。
 */
public record Hit(Segment segment, double score) {
}
