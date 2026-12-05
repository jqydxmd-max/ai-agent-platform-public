package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.AgentRequest;
import com.local.aiagentplatform.model.CreateSessionRequest;
import com.local.aiagentplatform.model.DiscussionSession;
import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.ModelConfigRequest;
import com.local.aiagentplatform.model.SessionMessage;
import com.local.aiagentplatform.model.UpdateSessionRequest;
import com.local.aiagentplatform.repository.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "app.data-root=target/session-test-data")
class SessionServiceTests {

    @Autowired
    private ModelConfigService modelConfigService;

    @Autowired
    private AgentService agentService;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private FileStorageService fileStorageService;

    @Test
    void storesSessionHistoryAsJsonLinesAndKeepsOrderedSequence() throws Exception {
        ModelConfig modelConfig = modelConfigService.create(new ModelConfigRequest(
                "Session test model",
                "OpenAI-compatible",
                "test-model",
                "http://localhost:1234/v1",
                "test-secret-never-log",
                true
        ));
        Agent firstAgent = agentService.create(new AgentRequest(
                "First participant",
                "Respond clearly.",
                modelConfig.id(),
                true
        ));
        Agent secondAgent = agentService.create(new AgentRequest(
                "Second participant",
                "Challenge assumptions.",
                modelConfig.id(),
                true
        ));

        DiscussionSession created = sessionService.create(new CreateSessionRequest(
                "Test discussion",
                List.of(firstAgent.id(), secondAgent.id())
        ));
        SessionMessage userMessage = sessionService.appendUserMessage(
                created.id(),
                "Discuss a local JSONL design."
        );
        SessionMessage agentMessage = sessionService.appendAgentMessage(
                created.id(),
                firstAgent.id(),
                "JSONL keeps each message append-only."
        );

        assertEquals(1, userMessage.sequence());
        assertEquals(2, agentMessage.sequence());
        assertEquals(
                List.of(userMessage, agentMessage),
                sessionService.findMessages(created.id(), 0)
        );
        assertEquals(List.of(agentMessage), sessionService.findMessages(created.id(), 1));

        String relativePath = "sessions/" + created.id() + "/messages.jsonl";
        List<String> lines = Files.readAllLines(fileStorageService.resolve(relativePath));
        assertEquals(2, lines.size());
        assertTrue(lines.stream().allMatch(line -> line.startsWith("{") && line.endsWith("}")));

        DiscussionSession renamed = sessionService.update(
                created.id(),
                new UpdateSessionRequest("Renamed discussion")
        );
        assertEquals("Renamed discussion", renamed.title());
        assertTrue(sessionService.findAll().stream()
                .anyMatch(session -> session.id().equals(created.id())));

        Agent unrelatedAgent = agentService.create(new AgentRequest(
                "Unrelated participant",
                "Keep responses concise.",
                modelConfig.id(),
                true
        ));
        assertThrows(
                ResponseStatusException.class,
                () -> sessionService.appendAgentMessage(
                        created.id(),
                        unrelatedAgent.id(),
                        "This agent is not part of the session."
                )
        );

        sessionService.delete(created.id());
        assertThrows(ResponseStatusException.class, () -> sessionService.getById(created.id()));
    }
}
