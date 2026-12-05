package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.AgentRequest;
import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.ModelConfigRequest;
import com.local.aiagentplatform.model.ModelConfigResponse;
import com.local.aiagentplatform.repository.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "app.data-root=target/test-data")
class ModelConfigAndAgentServiceTests {

    private static final String API_KEY = "test-secret-never-log";

    @Autowired
    private ModelConfigService modelConfigService;

    @Autowired
    private AgentService agentService;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void persistsModelConfigsMasksKeysAndProtectsAgentReferences() throws Exception {
        ModelConfig created = modelConfigService.create(new ModelConfigRequest(
                "Test model",
                "OpenAI-compatible",
                "test-model",
                "http://localhost:1234/v1",
                API_KEY,
                true
        ));

        ModelConfigResponse response = ModelConfigResponse.from(created);
        String responseJson = objectMapper.writeValueAsString(response);
        assertEquals(ModelConfigResponse.API_KEY_MASK, response.apiKey());
        assertFalse(responseJson.contains(API_KEY));
        assertTrue(responseJson.contains(ModelConfigResponse.API_KEY_MASK));
        assertFalse(created.toString().contains(API_KEY));

        String persisted = Files.readString(fileStorageService.resolve("model_configs.json"));
        assertTrue(persisted.contains(API_KEY));

        ModelConfig updated = modelConfigService.update(created.id(), new ModelConfigRequest(
                "Renamed model",
                "OpenAI-compatible",
                "test-model",
                "http://localhost:1234/v1",
                ModelConfigResponse.API_KEY_MASK,
                false
        ));
        assertEquals(API_KEY, updated.apiKey());
        assertEquals("Renamed model", modelConfigService.getById(created.id()).name());

        Agent agent = agentService.create(new AgentRequest(
                "First agent",
                "Discuss the topic carefully.",
                created.id(),
                true
        ));
        assertEquals(created.id(), agentService.getById(agent.id()).modelConfigId());
        assertEquals(List.of(agent), agentService.findAll());

        assertThrows(
                ResponseStatusException.class,
                () -> modelConfigService.delete(created.id())
        );


        agentService.delete(agent.id());
        modelConfigService.delete(created.id());
        assertTrue(modelConfigService.findAll().isEmpty());
    }

    @Test
    void rejectsAgentsWithMissingModelConfigs() {
        assertThrows(
                ResponseStatusException.class,
                () -> agentService.create(new AgentRequest(
                        "Orphan agent",
                        "Prompt",
                        "missing-config",
                        true
                ))
        );


    }
}
