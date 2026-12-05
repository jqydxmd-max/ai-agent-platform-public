package com.local.aiagentplatform.repository;

import tools.jackson.databind.ObjectMapper;
import com.local.aiagentplatform.config.DataStorageInitializer;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Component
public class FileStorageService {

    private final ObjectMapper objectMapper;
    private final Path rootPath;
    private final Object accessLock = new Object();

    public FileStorageService(
            ObjectMapper objectMapper,
            DataStorageInitializer initializer) {
        this.objectMapper = objectMapper;
        this.rootPath = initializer.getRootPath();
    }

    /**
     * 根据相对路径获取数据文件路径
     */
    public Path resolve(String relativePath) {
        Path path = rootPath.resolve(relativePath).normalize();

        if (!path.startsWith(rootPath)) {
            throw new IllegalArgumentException("非法的数据文件路径");
        }

        return path;
    }

    /**
     * 读取 JSON 文件
     */
    public <T> T readJson(String relativePath, Class<T> type) {
        Path path = resolve(relativePath);

        if (!Files.exists(path)) {
            throw new IllegalStateException("文件不存在：" + relativePath);
        }

        try {
            return objectMapper.readValue(path.toFile(), type);
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "JSON 文件读取失败：" + relativePath, e
            );
        }
    }

    /**
     * 读取 JSON 数组文件
     */
    public <T> List<T> readJsonList(String relativePath, Class<T> itemType) {
        Path path = resolve(relativePath);

        if (!Files.exists(path)) {
            throw new IllegalStateException("文件不存在：" + relativePath);
        }

        try {
            return objectMapper.readerForListOf(itemType).readValue(path.toFile());
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "JSON 文件读取失败：" + relativePath, e
            );
        }
    }

    /**
     * 读取 JSON Lines 文件
     */
    public <T> List<T> readJsonLines(String relativePath, Class<T> itemType) {
        Path path = resolve(relativePath);
        if (!Files.exists(path)) {
            return List.of();
        }

        try {
            List<T> values = new ArrayList<>();
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    values.add(objectMapper.readValue(line, itemType));
                }
            }
            return List.copyOf(values);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException(
                    "JSONL 文件读取失败：" + relativePath, e
            );
        }
    }

    /**
     * 追加一条 JSON Lines 记录
     */
    public void appendJsonLine(String relativePath, Object data) {
        Path target = resolve(relativePath);
        Path parent = target.getParent();

        try {
            Files.createDirectories(parent);
            String line = objectMapper.writeValueAsString(data) + "\n";
            Files.writeString(
                    target,
                    line,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            throw new IllegalStateException("JSONL 文件写入失败：" + relativePath, e);
        }
    }

    /**
     * 串行执行本地 JSON 的读改写操作，避免并发请求覆盖彼此的更新。
     */
    public <T> T withExclusiveAccess(Supplier<T> operation) {
        synchronized (accessLock) {
            return operation.get();
        }
    }

    /**
     * 原子写入 JSON 文件
     */
    public void writeJsonAtomically(String relativePath, Object data) {
        Path target = resolve(relativePath);
        Path parent = target.getParent();

        try {
            Files.createDirectories(parent);

            Path tempFile = Files.createTempFile(parent, "storage-", ".tmp");

            try {
                objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValue(tempFile.toFile(), data);

                try {
                    Files.move(
                            tempFile,
                            target,
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING
                    );
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(
                            tempFile,
                            target,
                            StandardCopyOption.REPLACE_EXISTING
                    );
                }
            } finally {
                Files.deleteIfExists(tempFile);
            }

        } catch (IOException e) {
            throw new IllegalStateException("JSON 文件写入失败：" + relativePath, e);
        }
    }
}
