package com.coursemind.vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 内存向量存储，用于单元测试与无数据库场景。
 */
public class InMemoryVectorStore implements VectorStore {

    private final int dim;
    private final Map<String, Segment> segments = new LinkedHashMap<>();

    public InMemoryVectorStore(int dim) {
        this.dim = dim;
    }

    @Override
    public synchronized void addAll(List<Segment> list) {
        for (Segment segment : list) {
            if (segment.vector().length != dim) {
                throw new IllegalArgumentException("向量维度不一致: " + segment.vector().length);
            }
            segments.put(segment.id(), segment);
        }
    }

    @Override
    public synchronized List<Hit> search(float[] query, int topK, double minScore, Set<String> documentIds) {
        boolean filter = documentIds != null && !documentIds.isEmpty();
        List<Hit> hits = new ArrayList<>();
        for (Segment segment : segments.values()) {
            if (filter && !documentIds.contains(segment.documentId())) {
                continue;
            }
            double score = Cosine.toScore(Cosine.similarity(query, segment.vector()));
            if (score >= minScore) {
                hits.add(new Hit(segment, score));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed()
                .thenComparing(hit -> hit.segment().id()));
        return hits.size() > topK ? new ArrayList<>(hits.subList(0, topK)) : hits;
    }

    @Override
    public synchronized void removeByDocument(String documentId) {
        segments.values().removeIf(segment -> segment.documentId().equals(documentId));
    }

    @Override
    public synchronized void clear() {
        segments.clear();
    }

    @Override
    public synchronized int size() {
        return segments.size();
    }

    @Override
    public synchronized List<Segment> all() {
        return new ArrayList<>(segments.values());
    }

    @Override
    public boolean isCompatible() {
        return true;
    }
}
