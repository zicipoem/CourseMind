package com.coursemind.document;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.config.OllamaProperties;
import com.coursemind.config.RagProperties;
import com.coursemind.document.chunk.Chunk;
import com.coursemind.document.chunk.TextChunker;
import com.coursemind.document.ingest.DocumentParser;
import com.coursemind.document.ingest.ParsedDocument;
import com.coursemind.document.ingest.ParserRegistry;
import com.coursemind.vector.Segment;
import com.coursemind.vector.VectorStore;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 文档入库流水线：解析 → 切片 → 批量嵌入 → 写向量库 → 更新状态。
 * <p>当前为同步执行，T15 会改为异步任务。</p>
 */
@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);
    private static final int EMBED_BATCH = 16;

    private final ParserRegistry parsers;
    private final TextChunker chunker;
    private final EmbeddingModel embeddingModel;
    private final VectorStore vectorStore;
    private final DocumentRegistry registry;
    private final RagProperties rag;
    private final OllamaProperties ollama;
    private final Executor ingestExecutor;

    public IngestService(ParserRegistry parsers, TextChunker chunker, EmbeddingModel embeddingModel,
                         VectorStore vectorStore, DocumentRegistry registry,
                         RagProperties rag, OllamaProperties ollama,
                         @Qualifier("ingestExecutor") Executor ingestExecutor) {
        this.parsers = parsers;
        this.chunker = chunker;
        this.embeddingModel = embeddingModel;
        this.vectorStore = vectorStore;
        this.registry = registry;
        this.rag = rag;
        this.ollama = ollama;
        this.ingestExecutor = ingestExecutor;
    }

    /**
     * 异步提交入库任务。失败已在 {@link #ingest} 内标记，这里只记录日志。
     */
    public void submit(String documentId, Path file, String ext) {
        ingestExecutor.execute(() -> {
            try {
                ingest(documentId, file, ext);
            } catch (BusinessException e) {
                log.warn("异步入库失败 docId={} code={} message={}", documentId, e.code(), e.getMessage());
            } catch (RuntimeException e) {
                log.error("异步入库异常 docId={}", documentId, e);
            }
        });
    }

    /**
     * 把单个文件入库。失败时把文档标记为 FAILED 并抛出业务异常。
     */
    public void ingest(String documentId, Path file, String ext) {
        int progress = 5;
        try {
            registry.updateStatus(documentId, DocumentStatus.PARSING, progress, null, null);
            DocumentParser parser = parsers.forExt(ext);
            ParsedDocument parsed = parser.parse(file);

            registry.updateStatus(documentId, DocumentStatus.CHUNKING, 10, null, null);
            List<Chunk> chunks = chunker.chunk(parsed, rag);
            if (chunks.isEmpty()) {
                throw new BusinessException(ErrorCode.DOCUMENT_EMPTY, "未提取到有效文本");
            }

            registry.updateStatus(documentId, DocumentStatus.EMBEDDING, 15, null, null);
            int done = 0;
            for (int start = 0; start < chunks.size(); start += EMBED_BATCH) {
                int end = Math.min(chunks.size(), start + EMBED_BATCH);
                List<Chunk> batch = chunks.subList(start, end);
                List<TextSegment> segments = batch.stream()
                        .map(chunk -> TextSegment.from(chunk.text()))
                        .toList();

                Response<List<Embedding>> response = embeddingModel.embedAll(segments);
                List<Embedding> embeddings = response.content();
                if (embeddings.size() != batch.size()) {
                    throw new BusinessException(ErrorCode.INTERNAL_ERROR,
                            "嵌入模型返回数量不一致: " + embeddings.size() + " vs " + batch.size());
                }

                List<Segment> toStore = new ArrayList<>(batch.size());
                for (int i = 0; i < batch.size(); i++) {
                    Chunk chunk = batch.get(i);
                    float[] vector = embeddings.get(i).vector();
                    if (vector.length != ollama.getEmbeddingDim()) {
                        throw new BusinessException(ErrorCode.INTERNAL_ERROR,
                                "嵌入维度为 " + vector.length + "，与配置 " + ollama.getEmbeddingDim() + " 不一致");
                    }
                    toStore.add(new Segment(
                            documentId + "#" + chunk.index(),
                            documentId,
                            chunk.index(),
                            chunk.locator(),
                            chunk.text(),
                            vector));
                }
                vectorStore.addAll(toStore);

                done = end;
                progress = 15 + (int) Math.round(75.0 * done / chunks.size());
                registry.updateStatus(documentId, DocumentStatus.EMBEDDING, Math.min(progress, 90), null, null);
            }

            int pageCount = parsed.units().size();
            registry.updateReady(documentId, pageCount, chunks.size(), Instant.now(),
                    ollama.getEmbeddingModel(), ollama.getEmbeddingDim());
            log.info("文档入库完成 docId={} 单元数={} 块数={}", documentId, pageCount, chunks.size());
        } catch (BusinessException e) {
            markFailed(documentId, progress, e.code(), e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            log.error("文档入库失败 docId={}", documentId, e);
            markFailed(documentId, progress, ErrorCode.INTERNAL_ERROR, "入库失败: " + e.getMessage());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文档入库失败", e);
        }
    }

    private void markFailed(String documentId, int progress, ErrorCode code, String message) {
        try {
            vectorStore.removeByDocument(documentId);
            registry.updateStatus(documentId, DocumentStatus.FAILED, progress, code.name(), message);
        } catch (RuntimeException e) {
            log.warn("标记失败状态时出错 docId={}", documentId, e);
        }
    }
}
