package com.local.aiagentplatform.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateMessageRequest(
        @NotBlank
        @Size(max = 20000)
        String content
) {
    @Override
    public String toString() {
        return "CreateMessageRequest[content=[REDACTED]]";
    }
}