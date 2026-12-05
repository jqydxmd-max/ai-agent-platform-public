package com.local.aiagentplatform.model;

public record Agent(
        String id,
        String name,
        String systemPrompt,
        String modelConfigId,
        boolean enabled
) {
    @Override
    public String toString() {
        return "Agent[id=" + id
                + ", name=" + name
                + ", systemPrompt=[REDACTED]"
                + ", modelConfigId=" + modelConfigId
                + ", enabled=" + enabled
                + "]";
    }
}