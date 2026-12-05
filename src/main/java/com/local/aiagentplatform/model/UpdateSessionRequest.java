package com.local.aiagentplatform.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateSessionRequest(
        @NotBlank
        @Size(max = 200)
        String title
) {
}