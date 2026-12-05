package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.AppMeta;
import com.local.aiagentplatform.repository.FileStorageService;
import org.springframework.stereotype.Service;

@Service
public class AppMetaService {

    private final FileStorageService fileStorageService;

    public AppMetaService(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    public AppMeta getMeta() {
        return fileStorageService.readJson("meta.json", AppMeta.class);
    }
}
