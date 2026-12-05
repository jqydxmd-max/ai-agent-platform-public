package com.local.aiagentplatform.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ModelConfigRequest(
        @NotBlank
        @Size(max = 100)
        String name,

        @NotBlank
        @Size(max = 100)
        String provider,

        @NotBlank
        @Size(max = 200)
        String modelName,

        @NotBlank
        @Size(max = 2048)
        String baseUrl,

        String apiKey,

        boolean enabled
) {
    @Override
    public String toString() {
        return "ModelConfigRequest[name=" + name
                + ", provider=" + provider
                + ", modelName=" + modelName
                + ", baseUrl=" + baseUrl
                + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "" : "[REDACTED]")
                + ", enabled=" + enabled
                + "]";
    }
}