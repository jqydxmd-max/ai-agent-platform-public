package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.AgentRequest;
import com.local.aiagentplatform.model.CreateSessionRequest;
import com.local.aiagentplatform.model.DiscussionRunAccepted;
import com.local.aiagentplatform.model.DiscussionSession;
import com.local.aiagentplatform.model.MessageRole;
import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.ModelConfigRequest;
import com.local.aiagentplatform.model.RunDiscussionRequest;
import com.local.aiagentplatform.model.SessionMessage;
import com.local.aiagentplatform.repository.FileStorageService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "app.data-root=target/discussion-test-data")
class DiscussionOrchestratorTests {

    @Autowired
    private ModelConfigService modelConfigService;

    @Autowired
    private AgentService agentService;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private DiscussionOrchestrator discussionOrchestrator;

    @Autowired
    private ChatCompletionClient chatCompletionClient;

    private HttpServer provider;
    private final AtomicInteger providerCallCount = new AtomicInteger();
    private final ConcurrentLinkedQueue<String> requestBodies = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<String> authorizationHeaders = new ConcurrentLinkedQueue<>();
    private final AtomicReference<String> requestedPath = new AtomicReference<>();

    @AfterEach
    void stopProvider() {
        if (provider != null) {
            provider.stop(0);
        }
    }

    @Test
    void runsParticipantsSeriallyAndPersistsEachReply() throws Exception {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            requestBodies.add(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
            ));
            authorizationHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            int callNumber = providerCallCount.incrementAndGet();
            byte[] response = ("{\"choices\":[{\"message\":{\"content\":\"Mock reply "
                    + callNumber + "\"}}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        provider.start();

        ModelConfig modelConfig = modelConfigService.create(new ModelConfigRequest(
                "Mock provider",
                "OpenAI-compatible",
                "mock-chat-model",
                "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1",
                "mock-api-key",
                true
        ));
        Agent firstAgent = agentService.create(new AgentRequest(
                "First test agent",
                "Answer from the first perspective.",
                modelConfig.id(),
                true
        ));
        Agent secondAgent = agentService.create(new AgentRequest(
                "Second test agent",
                "Answer from the second perspective.",
                modelConfig.id(),
                true
        ));
        DiscussionSession session = sessionService.create(new CreateSessionRequest(
                "Serial run test",
                List.of(firstAgent.id(), secondAgent.id())
        ));
        sessionService.appendUserMessage(session.id(), "Compare two design choices.");

        assertThrows(
                ResponseStatusException.class,
                () -> discussionOrchestrator.start(session.id(), new RunDiscussionRequest(0))
        );

        DiscussionRunAccepted run = discussionOrchestrator.start(
                session.id(),
                new RunDiscussionRequest(1)
        );
        assertEquals(session.id(), run.sessionId());
        await().atMost(Duration.ofSeconds(10))
                .until(() -> !discussionOrchestrator.isRunning(session.id()));

        List<SessionMessage> messages = sessionService.findMessages(session.id(), 0);
        assertEquals(3, messages.size());
        assertEquals(MessageRole.USER, messages.get(0).role());
        assertEquals(firstAgent.id(), messages.get(1).agentId());
        assertEquals(secondAgent.id(), messages.get(2).agentId());
        assertEquals(2, providerCallCount.get());
        assertTrue(requestBodies.stream().allMatch(body -> body.contains("\"model\":\"mock-chat-model\"")));
        assertTrue(requestBodies.stream().allMatch(body -> body.contains("Compare two design choices.")));
        assertTrue(authorizationHeaders.stream().allMatch("Bearer mock-api-key"::equals));
        assertFalse(requestBodies.stream().anyMatch(body -> body.contains("mock-api-key")));
    }

    @Test
    void usesRootChatEndpointAndShowsSafeProviderStatus() throws Exception {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/chat/completions", exchange -> {
            requestedPath.set(exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            byte[] response = "provider error with sensitive payload"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, response.length);
            try (var output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        provider.start();

        ModelConfig config = new ModelConfig(
                "test-model-config",
                "Mock provider",
                "DeepSeek",
                "deepseek-flash",
                "http://127.0.0.1:" + provider.getAddress().getPort(),
                "mock-api-key",
                true
        );
        Agent agent = new Agent(
                "test-agent",
                "Test agent",
                "Answer clearly.",
                config.id(),
                true
        );
        SessionMessage userMessage = new SessionMessage(
                "test-message",
                "test-session",
                1,
                MessageRole.USER,
                null,
                "Hello",
                Instant.now()
        );

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> chatCompletionClient.complete(
                        config,
                        agent,
                        List.of(agent),
                        List.of(userMessage)
                )
        );

        assertEquals("/chat/completions", requestedPath.get());
        assertTrue(error.getReason().contains("HTTP 401"));
        assertFalse(error.getReason().contains("mock-api-key"));
        assertFalse(error.getReason().contains("sensitive payload"));
    }
}
