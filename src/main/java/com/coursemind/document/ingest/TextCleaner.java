package com.coursemind.document.ingest;

/**
 * 文本清洗：统一换行、去 BOM 与零宽字符、压缩多余空行。
 */
public final class TextCleaner {

    private TextCleaner() {
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n');
        text = text.replace("\uFEFF", "");
        text = text.replaceAll("[\u200B-\u200D\u2060]", "");
        text = text.replaceAll("[ \t]+\n", "\n");
        text = text.replaceAll("\n{3,}", "\n\n");
        return text.strip();
    }
}
