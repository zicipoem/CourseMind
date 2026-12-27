package com.coursemind.document.chunk;

import com.coursemind.config.RagProperties;
import com.coursemind.document.ingest.ParsedDocument;
import com.coursemind.document.ingest.ParsedUnit;
import com.coursemind.vector.Locator;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 文本切片器。
 * <p>页/幻灯片型文档以页为硬边界；段落型文档可跨段合并，locator 记为段落区间。
 * 切分优先落在中文句末标点，重叠也落在句首，避免把一句话劈成两半。</p>
 */
@Component
public class TextChunker {

    private static final String CLOSING_MARKS = "”’」』）)]】";

    public List<Chunk> chunk(ParsedDocument document, RagProperties cfg) {
        List<ParsedUnit> units = document.units();
        List<Chunk> chunks = new ArrayList<>();
        if (units.isEmpty()) {
            return chunks;
        }

        String type = units.get(0).locator().type();
        if (Locator.PAGE.equals(type) || Locator.SLIDE.equals(type)) {
            for (ParsedUnit unit : units) {
                for (Slice slice : slice(unit.text(), cfg)) {
                    addChunk(chunks, unit.locator(), unit.text().substring(slice.start, slice.end));
                }
            }
        } else {
            List<ParsedUnit> ordered = units;
            StringBuilder sb = new StringBuilder();
            int[] starts = new int[ordered.size()];
            int[] ends = new int[ordered.size()];
            for (int i = 0; i < ordered.size(); i++) {
                starts[i] = sb.length();
                sb.append(ordered.get(i).text());
                ends[i] = sb.length();
                if (i < ordered.size() - 1) {
                    sb.append('\n');
                }
            }
            String joined = sb.toString();
            for (Slice slice : slice(joined, cfg)) {
                int first = 0;
                while (first < ordered.size() - 1 && ends[first] <= slice.start) {
                    first++;
                }
                int last = ordered.size() - 1;
                while (last > 0 && starts[last] >= slice.end) {
                    last--;
                }
                Locator a = ordered.get(first).locator();
                Locator b = ordered.get(last).locator();
                addChunk(chunks, Locator.paragraph(a.start(), b.start()), joined.substring(slice.start, slice.end));
            }
        }
        return chunks;
    }

    private void addChunk(List<Chunk> chunks, Locator locator, String raw) {
        String text = raw.strip();
        if (text.isEmpty()) {
            return;
        }
        chunks.add(new Chunk(locator, text, chunks.size()));
    }

    /**
     * 把一段文本切成若干字符区间。区间是半开区间 [start, end)。
     */
    private List<Slice> slice(String text, RagProperties cfg) {
        List<Slice> result = new ArrayList<>();
        List<Sentence> sentences = sentences(text);
        if (sentences.isEmpty()) {
            return result;
        }

        int size = Math.max(1, cfg.getChunkSize());
        int overlap = Math.max(0, Math.min(cfg.getChunkOverlap(), size - 1));
        int min = Math.max(0, Math.min(cfg.getMinChunkSize(), size));

        int i = 0;
        while (i < sentences.size()) {
            int start = sentences.get(i).start;
            int end = sentences.get(i).end;
            int j = i + 1;
            while (j < sentences.size() && sentences.get(j).end - start <= size) {
                end = sentences.get(j).end;
                j++;
            }

            // 单句超长：按块长硬切，仍保留重叠，避免死循环
            if (end - start > 2 * size) {
                int p = start;
                while (p < end) {
                    int q = Math.min(end, p + size);
                    result.add(new Slice(p, q));
                    if (q >= end) {
                        break;
                    }
                    p = Math.max(p + 1, q - overlap);
                }
                i = j;
                continue;
            }

            // 尾块过小则并入前一块
            if (end - start < min && !result.isEmpty()) {
                Slice last = result.remove(result.size() - 1);
                start = last.start;
                end = Math.max(end, last.end);
            }
            result.add(new Slice(start, end));

            if (j >= sentences.size()) {
                break;
            }
            int target = end - overlap;
            int k = i + 1;
            while (k < j && sentences.get(k).start < target) {
                k++;
            }
            if (k >= j) {
                k = j;
            }
            i = Math.max(k, i + 1);
        }
        return result;
    }

    /**
     * 按中文/英文句末标点和换行切句，保留标点本身。
     */
    private List<Sentence> sentences(String text) {
        List<Sentence> list = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == '；'
                    || c == '!' || c == '?' || c == ';' || c == '\n') {
                int end = i + 1;
                while (end < text.length() && CLOSING_MARKS.indexOf(text.charAt(end)) >= 0) {
                    end++;
                }
                addSentence(list, text, start, end);
                start = end;
                i = end - 1;
            }
        }
        addSentence(list, text, start, text.length());
        return list;
    }

    private void addSentence(List<Sentence> list, String text, int start, int end) {
        int s = start;
        int e = end;
        while (s < e && Character.isWhitespace(text.charAt(s))) {
            s++;
        }
        while (e > s && Character.isWhitespace(text.charAt(e - 1))) {
            e--;
        }
        if (e > s) {
            list.add(new Sentence(s, e));
        }
    }

    private record Sentence(int start, int end) {
    }

    private record Slice(int start, int end) {
    }
}
