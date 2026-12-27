package com.coursemind.rag;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 答案后处理：去掉思考标签、清理越界引用、空答案兜底。
 */
@Component
public class AnswerPostProcessor {

    private static final Pattern THINK = Pattern.compile("<think>.*?</think>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");
    private static final String FALLBACK = "根据已有资料无法回答这个问题。";

    public String clean(String raw, int sourceCount) {
        if (raw == null) {
            return FALLBACK;
        }
        String text = THINK.matcher(raw).replaceAll("").trim();
        Matcher matcher = CITATION.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            int n = Integer.parseInt(matcher.group(1));
            String replacement = (n >= 1 && n <= sourceCount) ? matcher.group() : "";
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? FALLBACK : cleaned;
    }

    public String fallback() {
        return FALLBACK;
    }
}
