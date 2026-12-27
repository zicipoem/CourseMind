package com.coursemind.rag;

import com.coursemind.config.RagProperties;
import com.coursemind.vector.Hit;
import com.coursemind.vector.Segment;
import com.coursemind.vector.VectorStore;
import dev.langchain4j.model.embedding.EmbeddingModel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 检索器：问题向量化 → 候选召回 → 阈值过滤 → 每文档限流 → 相邻去重 → 上下文长度截断。
 * <p>如果本地嵌入模型不可用（例如 Ollama 没启动），自动降级为关键词检索，
 * 这样配合已配置的外部 API 仍能“检索本地课件 + 外部模型生成答案”。</p>
 */
@Service
public class Retriever {

    private static final Logger log = LoggerFactory.getLogger(Retriever.class);
    private static final Pattern ASCII_WORD = Pattern.compile("[a-z0-9]+");
    private static final double KEYWORD_MIN_SCORE = 0.08;

    private final EmbeddingModel embeddingModel;
    private final VectorStore vectorStore;
    private final RagProperties rag;

    public Retriever(EmbeddingModel embeddingModel, VectorStore vectorStore, RagProperties rag) {
        this.embeddingModel = embeddingModel;
        this.vectorStore = vectorStore;
        this.rag = rag;
    }

    public List<Hit> retrieve(String question, Set<String> documentIds) {
        try {
            float[] query = embeddingModel.embed(question).content().vector();
            List<Hit> candidates = vectorStore.search(query, rag.getOverFetch(), 0.0, documentIds);
            return select(candidates, rag.getMinScore());
        } catch (RuntimeException embeddingError) {
            log.warn("查询向量化失败，改用关键词检索: {}", embeddingError.getMessage());
            return keywordRetrieve(question, documentIds);
        }
    }

    /**
     * 向量候选的统一筛选：绝对阈值 + 相对分差 + 每文档限流 + 相邻去重 + 上下文长度截断。
     */
    private List<Hit> select(List<Hit> candidates, double minScore) {
        List<Hit> selected = new ArrayList<>();
        if (candidates.isEmpty()) {
            return selected;
        }
        Map<String, Integer> perDocument = new HashMap<>();
        int contextChars = 0;

        // 相对分差：和最高分差得太远的片段即使过了绝对阈值也不采用，避免“陪跑来源”
        double best = candidates.get(0).score();
        double floor = Math.max(minScore, best - rag.getRelativeGap());

        for (Hit hit : candidates) {
            if (hit.score() < floor) {
                break;
            }
            String documentId = hit.segment().documentId();
            if (perDocument.getOrDefault(documentId, 0) >= rag.getMaxPerDocument()) {
                continue;
            }
            boolean adjacent = selected.stream().anyMatch(existing ->
                    existing.segment().documentId().equals(documentId)
                            && Math.abs(existing.segment().chunkIndex() - hit.segment().chunkIndex()) <= 1);
            if (adjacent) {
                continue;
            }
            if (!selected.isEmpty() && contextChars + hit.segment().text().length() > rag.getMaxContextChars()) {
                break;
            }
            selected.add(hit);
            perDocument.merge(documentId, 1, Integer::sum);
            contextChars += hit.segment().text().length();
            if (selected.size() >= rag.getMaxResults()) {
                break;
            }
        }
        return selected;
    }

    /**
     * 无向量检索时的兜底：按中文二元组 + 英文/数字词的命中比例给片段打分。
     * 只在本地嵌入模型调用失败时使用，正常问答仍然走向量检索。
     */
    private List<Hit> keywordRetrieve(String question, Set<String> documentIds) {
        Set<String> queryTokens = tokens(question);
        if (queryTokens.isEmpty()) {
            return List.of();
        }
        boolean filterByDoc = documentIds != null && !documentIds.isEmpty();
        List<Hit> hits = new ArrayList<>();
        for (Segment segment : vectorStore.all()) {
            if (filterByDoc && !documentIds.contains(segment.documentId())) {
                continue;
            }
            Set<String> segmentTokens = tokens(segment.text());
            int matched = 0;
            for (String token : queryTokens) {
                if (segmentTokens.contains(token)) {
                    matched++;
                }
            }
            if (matched == 0) {
                continue;
            }
            double score = (double) matched / queryTokens.size();
            if (score >= KEYWORD_MIN_SCORE) {
                hits.add(new Hit(segment, score));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed()
                .thenComparing(hit -> hit.segment().id()));
        if (hits.size() > rag.getOverFetch()) {
            hits = new ArrayList<>(hits.subList(0, rag.getOverFetch()));
        }
        return select(hits, KEYWORD_MIN_SCORE);
    }

    private Set<String> tokens(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        Matcher matcher = ASCII_WORD.matcher(lower);
        while (matcher.find()) {
            String word = matcher.group();
            if (word.length() >= 2) {
                tokens.add(word);
            }
        }
        StringBuilder han = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                han.append(c);
            } else {
                addHanBigrams(han, tokens);
                han.setLength(0);
            }
        }
        addHanBigrams(han, tokens);
        return tokens;
    }

    private void addHanBigrams(StringBuilder run, Set<String> tokens) {
        for (int i = 0; i + 1 < run.length(); i++) {
            tokens.add(run.substring(i, i + 2));
        }
    }
}
