package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.CreateSessionRequest;
import com.local.aiagentplatform.model.DiscussionSession;
import com.local.aiagentplatform.model.MessageRole;
import com.local.aiagentplatform.model.SessionMessage;
import com.local.aiagentplatform.model.UpdateSessionRequest;
import com.local.aiagentplatform.repository.FileStorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class SessionService {

    private static final String SESSIONS_DIRECTORY = "sessions";

    private final FileStorageService fileStorageService;
    private final AgentService agentService;
    private final SessionEventHub sessionEventHub;

    public SessionService(
            FileStorageService fileStorageService,
            AgentService agentService,
            SessionEventHub sessionEventHub) {
        this.fileStorageService = fileStorageService;
        this.agentService = agentService;
        this.sessionEventHub = sessionEventHub;
    }

    public List<DiscussionSession> findAll() {
        Path sessionsPath = fileStorageService.resolve(SESSIONS_DIRECTORY);
        try (Stream<Path> entries = Files.list(sessionsPath)) {
            return entries
                    .filter(Files::isDirectory)
                    .filter(path -> isCanonicalUuid(path.getFileName().toString()))
                    .map(path -> fileStorageService.readJson(
                            sessionFile(path.getFileName().toString()),
                            DiscussionSession.class
                    ))
                    .sorted(Comparator.comparing(DiscussionSession::updatedAt).reversed())
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("会话列表读取失败", e);
        }
    }

    public DiscussionSession getById(String id) {
        String fileName = sessionFile(id);
        Path filePath = fileStorageService.resolve(fileName);
        if (!Files.exists(filePath)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "会话不存在");
        }
        return fileStorageService.readJson(fileName, DiscussionSession.class);
    }

    public DiscussionSession create(CreateSessionRequest request) {
        return fileStorageService.withExclusiveAccess(() -> {
            validateAgents(request.agentIds());
            Instant now = Instant.now();
            DiscussionSession session = new DiscussionSession(
                    UUID.randomUUID().toString(),
                    request.title().trim(),
                    request.agentIds(),
                    now,
                    now
            );
            fileStorageService.writeJsonAtomically(sessionFile(session.id()), session);
            return session;
        });
    }

    public DiscussionSession update(String id, UpdateSessionRequest request) {
        return fileStorageService.withExclusiveAccess(() -> {
            DiscussionSession existing = getById(id);
            DiscussionSession updated = new DiscussionSession(
                    existing.id(),
                    request.title().trim(),
                    existing.agentIds(),
                    existing.createdAt(),
                    Instant.now()
            );
            fileStorageService.writeJsonAtomically(sessionFile(id), updated);
            return updated;
        });
    }

    public void delete(String id) {
        fileStorageService.withExclusiveAccess(() -> {
            getById(id);
            Path source = fileStorageService.resolve(sessionDirectory(id));
            Path trashRoot = fileStorageService.resolve("trash");
            Path destination = trashRoot.resolve("session-" + id + "-" + UUID.randomUUID());
            try {
                Files.createDirectories(trashRoot);
                try {
                    Files.move(source, destination, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                    Files.move(source, destination);
                }
            } catch (IOException e) {
                throw new IllegalStateException("会话移入回收目录失败", e);
            }
            return null;
        });
        sessionEventHub.closeSession(id);
    }

    public List<SessionMessage> findMessages(String sessionId, long afterSequence) {
        if (afterSequence < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "afterSequence 不能小于 0");
        }
        getById(sessionId);
        return fileStorageService.readJsonLines(messagesFile(sessionId), SessionMessage.class)
                .stream()
                .filter(message -> message.sequence() > afterSequence)
                .toList();
    }

    public SessionMessage appendUserMessage(String sessionId, String content) {
        return appendMessage(sessionId, MessageRole.USER, null, content);
    }

    public SessionMessage appendAgentMessage(String sessionId, String agentId, String content) {
        return appendMessage(sessionId, MessageRole.AGENT, agentId, content);
    }

    private SessionMessage appendMessage(
            String sessionId,
            MessageRole role,
            String agentId,
            String content) {
        SessionMessage message = fileStorageService.withExclusiveAccess(() -> {
            DiscussionSession session = getById(sessionId);
            if (role == MessageRole.AGENT && !session.agentIds().contains(agentId)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "该 Agent 不属于此会话"
                );
            }

            List<SessionMessage> messages = fileStorageService.readJsonLines(
                    messagesFile(sessionId),
                    SessionMessage.class
            );
            long sequence = messages.isEmpty()
                    ? 1
                    : messages.get(messages.size() - 1).sequence() + 1;
            Instant now = Instant.now();
            SessionMessage created = new SessionMessage(
                    UUID.randomUUID().toString(),
                    sessionId,
                    sequence,
                    role,
                    agentId,
                    content,
                    now
            );
            fileStorageService.appendJsonLine(messagesFile(sessionId), created);
            fileStorageService.writeJsonAtomically(
                    sessionFile(sessionId),
                    new DiscussionSession(
                            session.id(),
                            session.title(),
                            session.agentIds(),
                            session.createdAt(),
                            now
                    )
            );
            return created;
        });

        sessionEventHub.publish(message);
        return message;
    }

    private void validateAgents(List<String> agentIds) {
        if (agentIds == null || agentIds.size() < 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "会话至少需要两个 Agent"
            );
        }
        Set<String> distinctIds = new HashSet<>(agentIds);
        if (distinctIds.size() != agentIds.size()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "会话中的 Agent 不能重复"
            );
        }

        List<Agent> availableAgents = agentService.findAll();
        for (String agentId : agentIds) {
            Agent agent = availableAgents.stream()
                    .filter(candidate -> candidate.id().equals(agentId))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "会话引用了不存在的 Agent"
                    ));
            if (!agent.enabled()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "会话不能使用已停用的 Agent"
                );
            }
        }
    }

    private String sessionFile(String id) {
        if (!isCanonicalUuid(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "会话不存在");
        }
        return sessionDirectory(id) + "/session.json";
    }

    private String messagesFile(String id) {
        if (!isCanonicalUuid(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "会话不存在");
        }
        return sessionDirectory(id) + "/messages.jsonl";
    }

    private String sessionDirectory(String id) {
        return SESSIONS_DIRECTORY + "/" + id;
    }

    private boolean isCanonicalUuid(String value) {
        try {
            return UUID.fromString(value).toString().equals(value);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}