package com.coursemind.db;

import java.sql.Statement;

/**
 * 数据库结构初始化。建表语句幂等，可重复执行。
 */
public final class Schema {

    private Schema() {
    }

    private static final String DOCUMENT_DDL = """
            CREATE TABLE IF NOT EXISTS document (
              id              TEXT PRIMARY KEY,
              filename        TEXT NOT NULL,
              ext             TEXT NOT NULL,
              size_bytes      INTEGER NOT NULL,
              sha256          TEXT NOT NULL UNIQUE,
              page_count      INTEGER NOT NULL DEFAULT 0,
              chunk_count     INTEGER NOT NULL DEFAULT 0,
              status          TEXT NOT NULL,
              progress        INTEGER NOT NULL DEFAULT 0,
              error_code      TEXT,
              error_message   TEXT,
              stored_file     TEXT NOT NULL,
              embedding_model TEXT,
              embedding_dim   INTEGER,
              uploaded_at     TEXT NOT NULL,
              completed_at    TEXT
            )
            """;

    private static final String SEGMENT_DDL = """
            CREATE TABLE IF NOT EXISTS segment (
              id            TEXT PRIMARY KEY,
              document_id   TEXT NOT NULL REFERENCES document(id) ON DELETE CASCADE,
              chunk_index   INTEGER NOT NULL,
              locator_type  TEXT NOT NULL,
              locator_start INTEGER NOT NULL,
              locator_end   INTEGER,
              content       TEXT NOT NULL,
              vector        BLOB NOT NULL,
              created_at    TEXT NOT NULL
            )
            """;

    private static final String META_DDL = """
            CREATE TABLE IF NOT EXISTS meta (
              key   TEXT PRIMARY KEY,
              value TEXT NOT NULL
            )
            """;

    private static final String EXAM_DDL = """
            CREATE TABLE IF NOT EXISTS exam_info (
              id               TEXT PRIMARY KEY,
              title            TEXT NOT NULL,
              exam_date        TEXT NOT NULL,
              start_time       TEXT NOT NULL,
              duration_minutes INTEGER NOT NULL,
              location         TEXT,
              seat_no          TEXT,
              notes            TEXT,
              updated_at       TEXT NOT NULL
            )
            """;

    private static final String TASK_DDL = """
            CREATE TABLE IF NOT EXISTS study_task (
              id          TEXT PRIMARY KEY,
              plan_date   TEXT NOT NULL,
              title       TEXT NOT NULL,
              est_minutes INTEGER NOT NULL,
              status      TEXT NOT NULL,
              sort_order  INTEGER NOT NULL,
              created_at  TEXT NOT NULL
            )
            """;

    /**
     * 初始化数据库：开启 WAL 与外键，创建核心表与备考表。
     */
    public static void init(Db db) {
        db.query(connection -> {
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA foreign_keys=ON");
                st.execute(DOCUMENT_DDL);
                st.execute(SEGMENT_DDL);
                st.execute(META_DDL);
                st.execute(EXAM_DDL);
                st.execute(TASK_DDL);
                st.execute("CREATE INDEX IF NOT EXISTS idx_segment_doc ON segment(document_id)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_task_date ON study_task(plan_date)");
            }
            return null;
        });
    }
}
