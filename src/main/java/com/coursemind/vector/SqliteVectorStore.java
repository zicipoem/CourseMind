package com.coursemind.vector;

import com.coursemind.db.Db;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SQLite 持久化 + 内存索引的向量存储。
 * <p>启动时全量加载到内存，检索为暴力余弦；写入先落库再更新内存。</p>
 */
public class SqliteVectorStore implements VectorStore {

    private static final String INSERT_SQL = """
            INSERT OR REPLACE INTO segment
              (id, document_id, chunk_index, locator_type, locator_start, locator_end, content, vector, created_at)
            VALUES (?,?,?,?,?,?,?,?,?)
            """;

    private final Db db;
    private final int dim;
    private final Map<String, Segment> segments = new ConcurrentHashMap<>();
    private volatile boolean compatible = true;

    public SqliteVectorStore(Db db, int dim) {
        if (dim <= 0) {
            throw new IllegalArgumentException("向量维度必须大于 0");
        }
        this.db = db;
        this.dim = dim;
        load();
    }

    private void load() {
        db.query(connection -> {
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT id, document_id, chunk_index, locator_type, locator_start, locator_end, content, vector FROM segment")) {
                while (rs.next()) {
                    float[] vector = VectorCodec.decode(rs.getBytes("vector"));
                    if (vector.length != dim) {
                        // 换嵌入模型后维度不一致：先跳过，等重建索引
                        compatible = false;
                        continue;
                    }
                    int locatorEnd = rs.getInt("locator_end");
                    Locator locator = new Locator(
                            rs.getString("locator_type"),
                            rs.getInt("locator_start"),
                            rs.wasNull() ? null : locatorEnd);
                    Segment segment = new Segment(
                            rs.getString("id"),
                            rs.getString("document_id"),
                            rs.getInt("chunk_index"),
                            locator,
                            rs.getString("content"),
                            vector);
                    segments.put(segment.id(), segment);
                }
            }
            return null;
        });
    }

    @Override
    public void addAll(List<Segment> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (Segment segment : list) {
            if (segment.vector().length != dim) {
                throw new IllegalArgumentException(
                        "向量维度不一致: 期望 " + dim + "，实际 " + segment.vector().length);
            }
        }
        db.inTx(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(INSERT_SQL)) {
                for (Segment segment : list) {
                    ps.setString(1, segment.id());
                    ps.setString(2, segment.documentId());
                    ps.setInt(3, segment.chunkIndex());
                    ps.setString(4, segment.locator().type());
                    ps.setInt(5, segment.locator().start());
                    if (segment.locator().end() == null) {
                        ps.setNull(6, java.sql.Types.INTEGER);
                    } else {
                        ps.setInt(6, segment.locator().end());
                    }
                    ps.setString(7, segment.text());
                    ps.setBytes(8, VectorCodec.encode(segment.vector()));
                    ps.setString(9, Instant.now().toString());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
        for (Segment segment : list) {
            segments.put(segment.id(), segment);
        }
    }

    @Override
    public List<Hit> search(float[] query, int topK, double minScore, Set<String> documentIds) {
        if (query.length != dim) {
            throw new IllegalArgumentException("查询向量维度不一致: 期望 " + dim + "，实际 " + query.length);
        }
        boolean filterByDoc = documentIds != null && !documentIds.isEmpty();
        List<Hit> hits = new ArrayList<>();
        for (Segment segment : segments.values()) {
            if (filterByDoc && !documentIds.contains(segment.documentId())) {
                continue;
            }
            double score = Cosine.toScore(Cosine.similarity(query, segment.vector()));
            if (score >= minScore) {
                hits.add(new Hit(segment, score));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed()
                .thenComparing(hit -> hit.segment().id()));
        if (hits.size() > topK) {
            return new ArrayList<>(hits.subList(0, topK));
        }
        return hits;
    }

    @Override
    public void removeByDocument(String documentId) {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM segment WHERE document_id=?")) {
                ps.setString(1, documentId);
                ps.executeUpdate();
            }
            return null;
        });
        segments.values().removeIf(segment -> segment.documentId().equals(documentId));
    }

    @Override
    public void clear() {
        db.query(connection -> {
            try (Statement st = connection.createStatement()) {
                st.executeUpdate("DELETE FROM segment");
            }
            return null;
        });
        segments.clear();
        compatible = true;
    }

    @Override
    public int size() {
        return segments.size();
    }

    @Override
    public List<Segment> all() {
        return new ArrayList<>(segments.values());
    }

    @Override
    public boolean isCompatible() {
        return compatible;
    }
}
