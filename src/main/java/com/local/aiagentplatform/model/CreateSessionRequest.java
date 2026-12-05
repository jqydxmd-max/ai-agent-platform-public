package com.local.aiagentplatform.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateSessionRequest(
        @NotBlank
        @Size(max = 200)
        String title,

        @NotNull
        @Size(min = 2)
        List<@NotBlank String> agentIds
) {
}