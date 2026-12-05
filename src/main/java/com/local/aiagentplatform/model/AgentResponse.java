package com.local.aiagentplatform.model;

public record AgentResponse(
        String id,
        String name,
        String systemPrompt,
        String modelConfigId,
        boolean enabled
) {
    public static AgentResponse from(Agent agent) {
        return new AgentResponse(
                agent.id(),
                agent.name(),
                agent.systemPrompt(),
                agent.modelConfigId(),
                agent.enabled()
        );
    }
}