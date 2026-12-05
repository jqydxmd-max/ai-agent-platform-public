package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.ModelConfigRequest;
import com.local.aiagentplatform.model.ModelConfigResponse;
import com.local.aiagentplatform.repository.FileStorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ModelConfigService {

    private static final String FILE_NAME = "model_configs.json";

    private final FileStorageService fileStorageService;

    public ModelConfigService(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    public List<ModelConfig> findAll() {
        return List.copyOf(readAll());
    }

    public Optional<ModelConfig> findById(String id) {
        return readAll().stream()
                .filter(config -> config.id().equals(id))
                .findFirst();
    }

    public ModelConfig getById(String id) {
        return findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "模型配置不存在")
        );
    }

    public boolean existsById(String id) {
        return findById(id).isPresent();
    }

    public ModelConfig create(ModelConfigRequest request) {
        if (request.apiKey() == null || request.apiKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "API Key 不能为空");
        }

        return fileStorageService.withExclusiveAccess(() -> {
            List<ModelConfig> configs = new ArrayList<>(readAll());
            ModelConfig config = new ModelConfig(
                    UUID.randomUUID().toString(),
                    request.name().trim(),
                    request.provider().trim(),
                    request.modelName().trim(),
                    request.baseUrl().trim(),
                    request.apiKey(),
                    request.enabled()
            );
            configs.add(config);
            writeAll(configs);
            return config;
        });
    }

    public ModelConfig update(String id, ModelConfigRequest request) {
        return fileStorageService.withExclusiveAccess(() -> {
            List<ModelConfig> configs = new ArrayList<>(readAll());
            int index = findIndex(configs, id);
            ModelConfig existing = configs.get(index);

            String apiKey = request.apiKey();
            if (apiKey == null || ModelConfigResponse.API_KEY_MASK.equals(apiKey)) {
                apiKey = existing.apiKey();
            }

            ModelConfig updated = new ModelConfig(
                    existing.id(),
                    request.name().trim(),
                    request.provider().trim(),
                    request.modelName().trim(),
                    request.baseUrl().trim(),
                    apiKey,
                    request.enabled()
            );
            configs.set(index, updated);
            writeAll(configs);
            return updated;
        });
    }

    public void delete(String id) {
        fileStorageService.withExclusiveAccess(() -> {
            List<ModelConfig> configs = new ArrayList<>(readAll());
            int index = findIndex(configs, id);
            boolean inUse = fileStorageService.readJsonList("agents.json", Agent.class)
                    .stream()
                    .anyMatch(agent -> agent.modelConfigId().equals(id));

            if (inUse) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "模型配置仍被 Agent 使用，暂不能删除"
                );
            }

            configs.remove(index);
            writeAll(configs);
            return null;
        });
    }

    private List<ModelConfig> readAll() {
        return fileStorageService.readJsonList(FILE_NAME, ModelConfig.class);
    }

    private void writeAll(List<ModelConfig> configs) {
        fileStorageService.writeJsonAtomically(FILE_NAME, configs);
    }

    private int findIndex(List<ModelConfig> configs, String id) {
        for (int i = 0; i < configs.size(); i++) {
            if (configs.get(i).id().equals(id)) {
                return i;
            }
        }

        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "模型配置不存在");
    }
}