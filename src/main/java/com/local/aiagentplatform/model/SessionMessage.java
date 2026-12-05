package com.local.aiagentplatform.model;

import java.time.Instant;

public record SessionMessage(
        String id,
        String sessionId,
        long sequence,
        MessageRole role,
        String agentId,
        String content,
        Instant createdAt
) {
    @Override
    public String toString() {
        return "SessionMessage[id=" + id
                + ", sessionId=" + sessionId
                + ", sequence=" + sequence
                + ", role=" + role
                + ", agentId=" + agentId
                + ", content=[REDACTED]"
                + ", createdAt=" + createdAt
                + "]";
    }
}