package com.local.aiagentplatform.model;

import java.time.Instant;

public record DiscussionRunAccepted(
        String runId,
        String sessionId,
        Instant acceptedAt
) {
}