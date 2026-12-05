package com.local.aiagentplatform.model;

public record ModelConfig(
        String id,
        String name,
        String provider,
        String modelName,
        String baseUrl,
        String apiKey,
        boolean enabled
) {
@Override
    public String toString() {
        return "ModelConfig[id=" + id
                + ", name=" + name
                + ", provider=" + provider
                + ", modelName=" + modelName
                + ", baseUrl=" + baseUrl
                + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "" : "[REDACTED]")
                + ", enabled=" + enabled
                + "]";
    }
}