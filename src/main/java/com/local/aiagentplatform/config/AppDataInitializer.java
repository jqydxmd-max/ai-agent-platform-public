package com.local.aiagentplatform.config;

import com.local.aiagentplatform.repository.FileStorageService;
import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;

@Component
@DependsOn("instanceLock")
public class AppDataInitializer {

    private final FileStorageService fileStorageService;

    public AppDataInitializer(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @PostConstruct
    public void initialize() {
        createIfAbsent("meta.json", Map.of(
                "schema_version", 1,
                "app_version", "0.1.0"
        ));

        createIfAbsent("settings.json", Map.of());

        createIfAbsent("model_configs.json", List.of());

        createIfAbsent("agents.json", List.of());

        createIfAbsent("index.json", Map.of());

        System.out.println("应用配置文件初始化完成");
    }

    private void createIfAbsent(String fileName, Object defaultData) {
        if (!Files.exists(fileStorageService.resolve(fileName))) {
            fileStorageService.writeJsonAtomically(fileName, defaultData);
        }
    }
}
