package com.coursemind.document;

import com.coursemind.db.Db;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 基于 SQLite 的文档注册表实现。
 */
@Repository
public class JdbcDocumentRegistry implements DocumentRegistry {

    private static final String COLUMNS = """
            id, filename, ext, size_bytes, sha256, page_count, chunk_count,
            status, progress, error_code, error_message, stored_file,
            embedding_model, embedding_dim, uploaded_at, completed_at
            """;

    private final Db db;

    public JdbcDocumentRegistry(Db db) {
        this.db = db;
    }

    @Override
    public void insert(DocumentRecord r) {
        String sql = "INSERT INTO document (" + COLUMNS + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, r.id());
                ps.setString(2, r.filename());
                ps.setString(3, r.ext());
                ps.setLong(4, r.sizeBytes());
                ps.setString(5, r.sha256());
                ps.setInt(6, r.pageCount());
                ps.setInt(7, r.chunkCount());
                ps.setString(8, r.status().name());
                ps.setInt(9, r.progress());
                ps.setString(10, r.errorCode());
                ps.setString(11, r.errorMessage());
                ps.setString(12, r.storedFile());
                ps.setString(13, r.embeddingModel());
                ps.setInt(14, r.embeddingDim());
                ps.setString(15, r.uploadedAt().toString());
                ps.setString(16, r.completedAt() == null ? null : r.completedAt().toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void updateStatus(String id, DocumentStatus status, int progress, String errorCode, String errorMessage) {
        String sql = "UPDATE document SET status=?, progress=?, error_code=?, error_message=? WHERE id=?";
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, status.name());
                ps.setInt(2, progress);
                ps.setString(3, errorCode);
                ps.setString(4, errorMessage);
                ps.setString(5, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void updateReady(String id, int pageCount, int chunkCount, Instant completedAt,
                            String embeddingModel, int embeddingDim) {
        String sql = """
                UPDATE document SET status='READY', progress=100, page_count=?, chunk_count=?,
                  completed_at=?, embedding_model=?, embedding_dim=?, error_code=NULL, error_message=NULL
                WHERE id=?
                """;
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setInt(1, pageCount);
                ps.setInt(2, chunkCount);
                ps.setString(3, completedAt.toString());
                ps.setString(4, embeddingModel);
                ps.setInt(5, embeddingDim);
                ps.setString(6, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public Optional<DocumentRecord> find(String id) {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("SELECT " + COLUMNS + " FROM document WHERE id=?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(map(rs)) : Optional.<DocumentRecord>empty();
                }
            }
        });
    }

    @Override
    public Optional<DocumentRecord> findBySha(String sha256) {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("SELECT " + COLUMNS + " FROM document WHERE sha256=?")) {
                ps.setString(1, sha256);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(map(rs)) : Optional.<DocumentRecord>empty();
                }
            }
        });
    }

    @Override
    public List<DocumentRecord> findAll() {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM document ORDER BY uploaded_at DESC")) {
                try (ResultSet rs = ps.executeQuery()) {
                    List<DocumentRecord> list = new ArrayList<>();
                    while (rs.next()) {
                        list.add(map(rs));
                    }
                    return list;
                }
            }
        });
    }

    @Override
    public void delete(String id) {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM document WHERE id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public int count() {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("SELECT COUNT(*) FROM document");
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    private DocumentRecord map(ResultSet rs) throws SQLException {
        String completed = rs.getString("completed_at");
        return new DocumentRecord(
                rs.getString("id"),
                rs.getString("filename"),
                rs.getString("ext"),
                rs.getLong("size_bytes"),
                rs.getString("sha256"),
                rs.getInt("page_count"),
                rs.getInt("chunk_count"),
                DocumentStatus.valueOf(rs.getString("status")),
                rs.getInt("progress"),
                rs.getString("error_code"),
                rs.getString("error_message"),
                Instant.parse(rs.getString("uploaded_at")),
                completed == null ? null : Instant.parse(completed),
                rs.getString("stored_file"),
                rs.getString("embedding_model"),
                rs.getInt("embedding_dim"));
    }
}
