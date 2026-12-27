package com.coursemind.config;

import com.coursemind.db.Db;
import com.coursemind.db.Schema;
import com.coursemind.vector.SqliteVectorStore;
import com.coursemind.vector.VectorStore;
import java.nio.file.Path;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 存储层装配：创建数据目录、打开 SQLite、初始化表结构、创建向量库。
 */
@Configuration
public class StorageConfig {

    @Bean(destroyMethod = "close")
    public Db db(AppProperties properties) {
        Path dir = properties.ensureDataDir();
        String dbPath = dir.resolve("coursemind.db").toString().replace('\\', '/');
        Db db = new Db("jdbc:sqlite:" + dbPath);
        Schema.init(db);
        return db;
    }

    @Bean
    public VectorStore vectorStore(Db db, OllamaProperties ollama) {
        return new SqliteVectorStore(db, ollama.getEmbeddingDim());
    }
}
