package com.coursemind.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 应用级配置：数据目录、允许的扩展名、单文件大小上限。
 */
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Path dataDir = Path.of("./data");
    private List<String> allowedExtensions = List.of("pdf", "ppt", "pptx", "doc", "docx", "md", "txt");
    private int maxFileSizeMb = 50;
    private int maxRequestSizeMb = 200;

    /**
     * 确保数据目录存在，返回绝对路径。
     */
    public Path ensureDataDir() {
        Path dir = dataDir.toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建数据目录: " + dir, e);
        }
        return dir;
    }

    public Path getDataDir() {
        return dataDir;
    }

    public void setDataDir(Path dataDir) {
        this.dataDir = dataDir;
    }

    public List<String> getAllowedExtensions() {
        return allowedExtensions;
    }

    public void setAllowedExtensions(List<String> allowedExtensions) {
        this.allowedExtensions = allowedExtensions;
    }

    public int getMaxFileSizeMb() {
        return maxFileSizeMb;
    }

    public void setMaxFileSizeMb(int maxFileSizeMb) {
        this.maxFileSizeMb = maxFileSizeMb;
    }

    public int getMaxRequestSizeMb() {
        return maxRequestSizeMb;
    }

    public void setMaxRequestSizeMb(int maxRequestSizeMb) {
        this.maxRequestSizeMb = maxRequestSizeMb;
    }
}
