package com.local.aiagentplatform.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class DataStorageInitializer {

    @Value("${app.data-root}")
    private String dataRoot;

    private Path rootPath;

    @PostConstruct
    public void initialize() {
        rootPath = Path.of(dataRoot).toAbsolutePath().normalize();

        try {
            Files.createDirectories(rootPath);
            Files.createDirectories(rootPath.resolve("sessions"));
            Files.createDirectories(rootPath.resolve("calls"));
            Files.createDirectories(rootPath.resolve("trash"));
            Files.createDirectories(rootPath.resolve("backup"));

            System.out.println("本地数据目录初始化完成：" + rootPath);
        } catch (IOException e) {
            throw new IllegalStateException("本地数据目录初始化失败", e);
        }
    }

    public Path getRootPath() {
        return rootPath;
    }
}
