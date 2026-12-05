package com.local.aiagentplatform.controller;

import com.local.aiagentplatform.model.CreateMessageRequest;
import com.local.aiagentplatform.model.CreateSessionRequest;
import com.local.aiagentplatform.model.DiscussionRunAccepted;
import com.local.aiagentplatform.model.DiscussionSession;
import com.local.aiagentplatform.model.RunDiscussionRequest;
import com.local.aiagentplatform.model.SessionMessage;
import com.local.aiagentplatform.model.UpdateSessionRequest;
import com.local.aiagentplatform.service.DiscussionOrchestrator;
import com.local.aiagentplatform.service.SessionEventHub;
import com.local.aiagentplatform.service.SessionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private final SessionService sessionService;
    private final SessionEventHub sessionEventHub;
    private final DiscussionOrchestrator discussionOrchestrator;

    public SessionController(
            SessionService sessionService,
            SessionEventHub sessionEventHub,
            DiscussionOrchestrator discussionOrchestrator) {
        this.sessionService = sessionService;
        this.sessionEventHub = sessionEventHub;
        this.discussionOrchestrator = discussionOrchestrator;
    }

    @GetMapping
    public List<DiscussionSession> findAll() {
        return sessionService.findAll();
    }

    @GetMapping("/{id}")
    public DiscussionSession getById(@PathVariable String id) {
        return sessionService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DiscussionSession create(@Valid @RequestBody CreateSessionRequest request) {
        return sessionService.create(request);
    }

    @PutMapping("/{id}")
    public DiscussionSession update(
            @PathVariable String id,
            @Valid @RequestBody UpdateSessionRequest request) {
        return sessionService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        sessionService.delete(id);
    }

    @GetMapping("/{id}/messages")
    public List<SessionMessage> findMessages(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") long afterSequence) {
        return sessionService.findMessages(id, afterSequence);
    }

    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionMessage appendUserMessage(
            @PathVariable String id,
            @Valid @RequestBody CreateMessageRequest request) {
        return sessionService.appendUserMessage(id, request.content());
    }

    @PostMapping("/{id}/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DiscussionRunAccepted runDiscussion(
            @PathVariable String id,
            @Valid @RequestBody RunDiscussionRequest request) {
        return discussionOrchestrator.start(id, request);
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String id) {
        sessionService.getById(id);
        return sessionEventHub.subscribe(id);
    }
}