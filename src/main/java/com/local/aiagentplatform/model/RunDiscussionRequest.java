package com.local.aiagentplatform.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record RunDiscussionRequest(
        @Min(1)
        @Max(10)
        int rounds
) {
}