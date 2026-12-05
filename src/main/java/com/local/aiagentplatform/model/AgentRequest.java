package com.local.aiagentplatform.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AgentRequest(
        @NotBlank
        @Size(max = 100)
        String name,

        @NotBlank
        String systemPrompt,

        @NotBlank
        String modelConfigId,

        boolean enabled
) {
    @Override
    public String toString() {
        return "AgentRequest[name=" + name
                + ", systemPrompt=[REDACTED]"
                + ", modelConfigId=" + modelConfigId
                + ", enabled=" + enabled
                + "]";
    }
}