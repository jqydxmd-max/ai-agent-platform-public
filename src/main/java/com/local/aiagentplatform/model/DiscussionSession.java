package com.local.aiagentplatform.model;

import java.time.Instant;
import java.util.List;

public record DiscussionSession(
        String id,
        String title,
        List<String> agentIds,
        Instant createdAt,
        Instant updatedAt
) {
    public DiscussionSession {
        agentIds = List.copyOf(agentIds);
    }
}