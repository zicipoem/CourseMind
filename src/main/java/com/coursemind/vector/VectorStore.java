package com.coursemind.vector;

import java.util.List;
import java.util.Set;

/**
 * 向量存储：写入片段、按余弦相似度检索、按文档删除。
 */
public interface VectorStore {

    void addAll(List<Segment> segments);

    /**
     * @param query      查询向量
     * @param topK       最多返回条数
     * @param minScore   最低分（0-1，口径为 (cos+1)/2）
     * @param documentIds 限定文档范围，null 或空表示全库
     */
    List<Hit> search(float[] query, int topK, double minScore, Set<String> documentIds);

    void removeByDocument(String documentId);

    void clear();

    int size();

    /**
     * 返回当前已加载的全部片段（只读快照），供本地嵌入不可用时做关键词兜底检索。
     */
    List<Segment> all();

    /**
     * 已加载的向量维度是否与当前配置一致。换嵌入模型后可能为 false，需要重建索引。
     */
    boolean isCompatible();
}
