package com.coursemind.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 检索与切片参数，对应 application.yml 的 rag 前缀。
 */
@ConfigurationProperties(prefix = "rag")
public class RagProperties {

    private int chunkSize = 500;
    private int chunkOverlap = 50;
    private int minChunkSize = 80;
    private int maxResults = 5;
    private int overFetch = 15;
    private double minScore = 0.68;
    private double relativeGap = 0.10;
    private int maxPerDocument = 2;
    private int maxContextChars = 4000;
    private int maxHistoryTurns = 3;

    public int getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    public int getChunkOverlap() {
        return chunkOverlap;
    }

    public void setChunkOverlap(int chunkOverlap) {
        this.chunkOverlap = chunkOverlap;
    }

    public int getMinChunkSize() {
        return minChunkSize;
    }

    public void setMinChunkSize(int minChunkSize) {
        this.minChunkSize = minChunkSize;
    }

    public int getMaxResults() {
        return maxResults;
    }

    public void setMaxResults(int maxResults) {
        this.maxResults = maxResults;
    }

    public int getOverFetch() {
        return overFetch;
    }

    public void setOverFetch(int overFetch) {
        this.overFetch = overFetch;
    }

    public double getMinScore() {
        return minScore;
    }

    public void setMinScore(double minScore) {
        this.minScore = minScore;
    }

    public double getRelativeGap() {
        return relativeGap;
    }

    public void setRelativeGap(double relativeGap) {
        this.relativeGap = relativeGap;
    }

    public int getMaxPerDocument() {
        return maxPerDocument;
    }

    public void setMaxPerDocument(int maxPerDocument) {
        this.maxPerDocument = maxPerDocument;
    }

    public int getMaxContextChars() {
        return maxContextChars;
    }

    public void setMaxContextChars(int maxContextChars) {
        this.maxContextChars = maxContextChars;
    }

    public int getMaxHistoryTurns() {
        return maxHistoryTurns;
    }

    public void setMaxHistoryTurns(int maxHistoryTurns) {
        this.maxHistoryTurns = maxHistoryTurns;
    }
}
