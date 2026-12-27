package com.coursemind.vector;

/**
 * 余弦相似度。零向量与任何向量的相似度记为 0。
 */
public final class Cosine {

    private Cosine() {
    }

    public static double similarity(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new IllegalArgumentException("向量维度不一致: " + a.length + " vs " + b.length);
        }
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        double value = dot / (Math.sqrt(normA) * Math.sqrt(normB));
        return Math.max(-1, Math.min(1, value));
    }

    /**
     * 把余弦相似度映射到 0-1，便于展示与设置阈值。
     */
    public static double toScore(double cosine) {
        double score = (cosine + 1) / 2;
        return Math.round(score * 10000) / 10000.0;
    }
}
