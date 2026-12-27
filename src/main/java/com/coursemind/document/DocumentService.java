package com.coursemind.document;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.config.AppProperties;
import com.coursemind.document.dto.DocumentError;
import com.coursemind.document.dto.DocumentView;
import com.coursemind.document.dto.UploadItem;
import com.coursemind.document.dto.UploadResponse;
import com.coursemind.vector.VectorStore;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档接口的业务编排：校验、去重、落盘、调用入库流水线、删除与读取。
 */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final long MB = 1024L * 1024L;

    private final AppProperties app;
    private final DocumentRegistry registry;
    private final IngestService ingestService;
    private final VectorStore vectorStore;

    public DocumentService(AppProperties app, DocumentRegistry registry,
                           IngestService ingestService, VectorStore vectorStore) {
        this.app = app;
        this.registry = registry;
        this.ingestService = ingestService;
        this.vectorStore = vectorStore;
    }

    public UploadResponse upload(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new BusinessException(ErrorCode.NO_FILES, "没有收到文件", "请使用 files 字段上传");
        }
        validateSizes(files);

        List<UploadItem> items = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            items.add(handleOne(file));
        }
        if (items.isEmpty()) {
            throw new BusinessException(ErrorCode.NO_FILES, "没有收到有效文件");
        }
        return new UploadResponse(items);
    }

    private void validateSizes(List<MultipartFile> files) {
        long maxFile = (long) app.getMaxFileSizeMb() * MB;
        long maxRequest = (long) app.getMaxRequestSizeMb() * MB;
        long total = 0;
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            if (file.getSize() > maxFile) {
                throw new BusinessException(ErrorCode.REQUEST_TOO_LARGE,
                        "文件超过单文件大小限制: " + file.getOriginalFilename(),
                        "单文件不超过 " + app.getMaxFileSizeMb() + "MB");
            }
            total += file.getSize();
        }
        if (total > maxRequest) {
            throw new BusinessException(ErrorCode.REQUEST_TOO_LARGE,
                    "本次上传总大小超过限制", "单次不超过 " + app.getMaxRequestSizeMb() + "MB");
        }
    }

    private UploadItem handleOne(MultipartFile file) {
        String filename = sanitizeName(file.getOriginalFilename());
        String ext = extensionOf(filename);
        if (!app.getAllowedExtensions().contains(ext)) {
            return new UploadItem(null, filename, "REJECTED", false,
                    new DocumentError(ErrorCode.UNSUPPORTED_FILE_TYPE.name(),
                            "不支持的文件类型: " + (ext.isEmpty() ? "未知" : ext)));
        }

        String sha256 = sha256(file);
        Optional<DocumentRecord> existing = registry.findBySha(sha256);
        if (existing.isPresent()) {
            DocumentRecord record = existing.get();
            if (record.status() == DocumentStatus.READY) {
                return new UploadItem(record.id(), filename, "READY", true, null);
            }
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING,
                    "该文件正在处理中", "请稍后在课件列表中查看");
        }

        String documentId = "doc_" + UUID.randomUUID().toString().replace("-", "");
        Path target = app.ensureDataDir().resolve("uploads").resolve(documentId)
                .resolve("original." + ext);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存文件失败", e);
        }

        String storedFile = "uploads/" + documentId + "/original." + ext;
        DocumentRecord record = new DocumentRecord(
                documentId, filename, ext, file.getSize(), sha256,
                0, 0, DocumentStatus.QUEUED, 0, null, null,
                Instant.now(), null, storedFile, null, 0);
        registry.insert(record);

        try {
            ingestService.submit(documentId, target, ext);
            return new UploadItem(documentId, filename, "QUEUED", false, null);
        } catch (RuntimeException e) {
            log.error("提交入库任务失败 filename={}", filename, e);
            registry.updateStatus(documentId, DocumentStatus.FAILED, 0,
                    ErrorCode.INTERNAL_ERROR.name(), "任务队列繁忙，请稍后重试");
            return new UploadItem(documentId, filename, "FAILED", false,
                    new DocumentError(ErrorCode.INTERNAL_ERROR.name(), "任务队列繁忙，请稍后重试"));
        }
    }

    /**
     * 重试失败的文档：重置状态后重新提交入库。
     */
    public void retry(String id) {
        DocumentRecord record = findOrThrow(id);
        if (record.status() != DocumentStatus.FAILED) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "只有失败的文档可以重试");
        }
        Path file = app.ensureDataDir().resolve(record.storedFile()).normalize();
        if (!file.startsWith(app.ensureDataDir()) || !Files.isRegularFile(file)) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND, "原始文件不存在，无法重试");
        }
        registry.updateStatus(id, DocumentStatus.QUEUED, 0, null, null);
        ingestService.submit(id, file, record.ext());
        log.info("已重新提交入库 docId={}", id);
    }

    public List<DocumentView> list() {
        return registry.findAll().stream().map(this::toView).toList();
    }

    public DocumentView get(String id) {
        return toView(findOrThrow(id));
    }

    public void delete(String id) {
        DocumentRecord record = findOrThrow(id);
        vectorStore.removeByDocument(id);
        registry.delete(id);
        deleteRecursively(app.ensureDataDir().resolve("uploads").resolve(id));
        log.info("已删除文档 docId={} filename={}", id, record.filename());
    }

    public Resource file(String id) {
        DocumentRecord record = findOrThrow(id);
        Path dataDir = app.ensureDataDir();
        Path path = dataDir.resolve(record.storedFile()).normalize();
        if (!path.startsWith(dataDir) || !Files.isRegularFile(path)) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND, "原始文件不存在");
        }
        return new FileSystemResource(path);
    }

    private DocumentRecord findOrThrow(String id) {
        return registry.find(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND, "文档不存在: " + id));
    }

    private DocumentView toView(DocumentRecord record) {
        DocumentError error = record.errorCode() == null ? null
                : new DocumentError(record.errorCode(), record.errorMessage());
        return new DocumentView(
                record.id(), record.filename(), record.ext(), record.sizeBytes(),
                record.pageCount(), record.chunkCount(), record.status().name(),
                record.progress(), record.uploadedAt(), error);
    }

    private void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException e) {
            log.warn("删除文件目录失败: {}", dir, e);
        }
    }

    private String sanitizeName(String original) {
        if (original == null || original.isBlank()) {
            return "未命名";
        }
        String name = Path.of(original).getFileName().toString();
        return name.isBlank() ? "未命名" : name;
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sha256(MultipartFile file) {
        try (InputStream in = file.getInputStream();
             DigestInputStream digest = new DigestInputStream(in, MessageDigest.getInstance("SHA-256"))) {
            byte[] buffer = new byte[8192];
            while (digest.read(buffer) != -1) {
                // 读完即可
            }
            return HexFormat.of().formatHex(digest.getMessageDigest().digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "计算文件哈希失败", e);
        }
    }
}
