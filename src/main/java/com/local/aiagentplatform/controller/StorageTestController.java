package com.local.aiagentplatform.controller;

import com.local.aiagentplatform.model.StorageTestData;
import com.local.aiagentplatform.repository.FileStorageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StorageTestController {

    private final FileStorageService fileStorageService;

    public StorageTestController(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @GetMapping("/api/test/storage")
    public StorageTestData testStorage() {
        StorageTestData data = new StorageTestData(
                "AI Agent Platform",
                1
        );

        fileStorageService.writeJsonAtomically("test.json", data);

        return fileStorageService.readJson(
                "test.json",
                StorageTestData.class
        );
    }
}
