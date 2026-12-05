package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.AgentRequest;
import com.local.aiagentplatform.repository.FileStorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AgentService {

    private static final String FILE_NAME = "agents.json";

    private final FileStorageService fileStorageService;
    private final ModelConfigService modelConfigService;

    public AgentService(
            FileStorageService fileStorageService,
            ModelConfigService modelConfigService) {
        this.fileStorageService = fileStorageService;
        this.modelConfigService = modelConfigService;
    }

    public List<Agent> findAll() {
        return List.copyOf(readAll());
    }

    public Optional<Agent> findById(String id) {
        return readAll().stream()
                .filter(agent -> agent.id().equals(id))
                .findFirst();
    }

    public Agent getById(String id) {
        return findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Agent 不存在")
        );
    }

    public Agent create(AgentRequest request) {
        return fileStorageService.withExclusiveAccess(() -> {
            requireModelConfig(request.modelConfigId());
            List<Agent> agents = new ArrayList<>(readAll());
            Agent agent = new Agent(
                    UUID.randomUUID().toString(),
                    request.name().trim(),
                    request.systemPrompt(),
                    request.modelConfigId(),
                    request.enabled()
            );
            agents.add(agent);
            writeAll(agents);
            return agent;
        });
    }

    public Agent update(String id, AgentRequest request) {
        return fileStorageService.withExclusiveAccess(() -> {
            List<Agent> agents = new ArrayList<>(readAll());
            int index = findIndex(agents, id);
            requireModelConfig(request.modelConfigId());

            Agent updated = new Agent(
                    agents.get(index).id(),
                    request.name().trim(),
                    request.systemPrompt(),
                    request.modelConfigId(),
                    request.enabled()
            );
            agents.set(index, updated);
            writeAll(agents);
            return updated;
        });
    }

    public void delete(String id) {
        fileStorageService.withExclusiveAccess(() -> {
            List<Agent> agents = new ArrayList<>(readAll());
            agents.remove(findIndex(agents, id));
            writeAll(agents);
            return null;
        });
    }

    public boolean usesModelConfig(String modelConfigId) {
        return readAll().stream()
                .anyMatch(agent -> agent.modelConfigId().equals(modelConfigId));
    }

    private void requireModelConfig(String modelConfigId) {
        if (!modelConfigService.existsById(modelConfigId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "引用的模型配置不存在"
            );
        }
    }

    private List<Agent> readAll() {
        return fileStorageService.readJsonList(FILE_NAME, Agent.class);
    }

    private void writeAll(List<Agent> agents) {
        fileStorageService.writeJsonAtomically(FILE_NAME, agents);
    }

    private int findIndex(List<Agent> agents, String id) {
        for (int i = 0; i < agents.size(); i++) {
            if (agents.get(i).id().equals(id)) {
                return i;
            }
        }

        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Agent 不存在");
    }
}