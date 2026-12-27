package com.coursemind.document;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.config.AppProperties;
import com.coursemind.vector.VectorStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 重建索引：按原始文件重新解析并嵌入全部 READY 文档。
 * <p>换嵌入模型后使用；运行状态通过健康检查暴露。</p>
 */
@Service
public class ReindexService {

    private static final Logger log = LoggerFactory.getLogger(ReindexService.class);

    private final DocumentRegistry registry;
    private final VectorStore vectorStore;
    private final IngestService ingestService;
    private final AppProperties app;
    private final Executor executor;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger done = new AtomicInteger(0);
    private final AtomicInteger total = new AtomicInteger(0);

    public ReindexService(DocumentRegistry registry, VectorStore vectorStore, IngestService ingestService,
                          AppProperties app, @Qualifier("ingestExecutor") Executor executor) {
        this.registry = registry;
        this.vectorStore = vectorStore;
        this.ingestService = ingestService;
        this.app = app;
        this.executor = executor;
    }

    public void start() {
        if (!running.compareAndSet(false, true)) {
            throw new BusinessException(ErrorCode.REINDEX_RUNNING, "重建索引正在进行中");
        }
        List<DocumentRecord> documents = registry.findAll().stream()
                .filter(record -> record.status() == DocumentStatus.READY)
                .toList();
        done.set(0);
        total.set(documents.size());

        executor.execute(() -> {
            try {
                vectorStore.clear();
                for (DocumentRecord record : documents) {
                    Path file = app.ensureDataDir().resolve(record.storedFile()).normalize();
                    if (!file.startsWith(app.ensureDataDir()) || !Files.isRegularFile(file)) {
                        log.warn("重建时原始文件缺失 docId={}", record.id());
                        done.incrementAndGet();
                        continue;
                    }
                    try {
                        ingestService.ingest(record.id(), file, record.ext());
                    } catch (RuntimeException e) {
                        log.warn("重建文档失败 docId={}: {}", record.id(), e.getMessage());
                    }
                    done.incrementAndGet();
                }
                log.info("重建索引完成 total={}", documents.size());
            } catch (RuntimeException e) {
                log.error("重建索引异常", e);
            } finally {
                running.set(false);
            }
        });
    }

    public boolean isRunning() {
        return running.get();
    }

    public int done() {
        return done.get();
    }

    public int total() {
        return total.get();
    }
}
