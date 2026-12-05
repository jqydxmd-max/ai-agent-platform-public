package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.DiscussionRunAccepted;
import com.local.aiagentplatform.model.DiscussionSession;
import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.RunDiscussionRequest;
import com.local.aiagentplatform.model.SessionMessage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DiscussionOrchestrator {

    private final SessionService sessionService;
    private final AgentService agentService;
    private final ModelConfigService modelConfigService;
    private final ChatCompletionClient chatCompletionClient;
    private final SessionEventHub sessionEventHub;
    private final Executor executor;
    private final Set<String> runningSessions = ConcurrentHashMap.newKeySet();

    public DiscussionOrchestrator(
            SessionService sessionService,
            AgentService agentService,
            ModelConfigService modelConfigService,
            ChatCompletionClient chatCompletionClient,
            SessionEventHub sessionEventHub,
            @Qualifier("discussionExecutor") Executor executor) {
        this.sessionService = sessionService;
        this.agentService = agentService;
        this.modelConfigService = modelConfigService;
        this.chatCompletionClient = chatCompletionClient;
        this.sessionEventHub = sessionEventHub;
        this.executor = executor;
    }

    public DiscussionRunAccepted start(String sessionId, RunDiscussionRequest request) {
        if (request == null || request.rounds() < 1 || request.rounds() > 10) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "讨论轮数必须在 1 到 10 之间"
            );
        }

        DiscussionSession session = sessionService.getById(sessionId);
        boolean hasUserMessage = sessionService.findMessages(sessionId, 0).stream()
                .anyMatch(message -> message.role()
                        == com.local.aiagentplatform.model.MessageRole.USER);
        if (!hasUserMessage) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "请先向会话发送一条用户消息"
            );
        }
        if (!runningSessions.add(sessionId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "此会话已有讨论任务在运行"
            );
        }

        String runId = UUID.randomUUID().toString();
        DiscussionRunAccepted accepted = new DiscussionRunAccepted(
                runId,
                sessionId,
                Instant.now()
        );
        sessionEventHub.publishEvent(sessionId, "discussion.started", accepted);

        try {
            executor.execute(() -> execute(session, runId, request.rounds()));
        } catch (RejectedExecutionException e) {
            runningSessions.remove(sessionId);
            sessionEventHub.publishEvent(
                    sessionId,
                    "discussion.failed",
                    Map.of("runId", runId, "message", "讨论任务队列已满")
            );
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "讨论任务队列已满"
            );
        }

        return accepted;
    }

    boolean isRunning(String sessionId) {
        return runningSessions.contains(sessionId);
    }

    private void execute(DiscussionSession session, String runId, int rounds) {
        String currentAgentName = "Agent";
        try {
            List<Agent> participants = session.agentIds().stream()
                    .map(agentService::getById)
                    .toList();

            for (int round = 1; round <= rounds; round++) {
                for (Agent agent : participants) {
                    currentAgentName = agent.name();
                    if (!agent.enabled()) {
                        throw new IllegalStateException("Agent is disabled");
                    }

                    ModelConfig modelConfig = modelConfigService.getById(agent.modelConfigId());
                    if (!modelConfig.enabled()) {
                        throw new IllegalStateException("Model configuration is disabled");
                    }

                    List<SessionMessage> history = sessionService.findMessages(session.id(), 0);
                    String content = chatCompletionClient.complete(
                            modelConfig,
                            agent,
                            participants,
                            history
                    );
                    sessionService.appendAgentMessage(session.id(), agent.id(), content);
                }
            }

            sessionEventHub.publishEvent(
                    session.id(),
                    "discussion.completed",
                    Map.of("runId", runId, "rounds", rounds)
            );
        } catch (Exception e) {
            sessionEventHub.publishEvent(
                    session.id(),
                    "discussion.failed",
                    Map.of(
                            "runId", runId,
                            "message", currentAgentName + " 调用失败：" + safeFailureMessage(e)
                    )
            );
        } finally {
            runningSessions.remove(session.id());
        }
    }

    private String safeFailureMessage(Exception error) {
        if (error instanceof ResponseStatusException responseError
                && responseError.getReason() != null
                && !responseError.getReason().isBlank()) {
            return responseError.getReason();
        }
        if (error instanceof IllegalStateException) {
            return "Agent 或模型配置已停用或不存在";
        }
        return "发生未预期错误，请检查讨论配置后重试";
    }
}
