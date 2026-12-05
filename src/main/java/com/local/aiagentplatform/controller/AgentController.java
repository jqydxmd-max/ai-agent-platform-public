package com.local.aiagentplatform.controller;

import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.AgentRequest;
import com.local.aiagentplatform.model.AgentResponse;
import com.local.aiagentplatform.service.AgentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/agents")
public class AgentController {

    private final AgentService agentService;

    public AgentController(AgentService agentService) {
        this.agentService = agentService;
    }

    @GetMapping
    public List<AgentResponse> findAll() {
        return agentService.findAll().stream()
                .map(AgentResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public AgentResponse findById(@PathVariable String id) {
        return AgentResponse.from(agentService.getById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AgentResponse create(@Valid @RequestBody AgentRequest request) {
        Agent created = agentService.create(request);
        return AgentResponse.from(created);
    }

    @PutMapping("/{id}")
    public AgentResponse update(
            @PathVariable String id,
            @Valid @RequestBody AgentRequest request) {
        return AgentResponse.from(agentService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        agentService.delete(id);
    }
}