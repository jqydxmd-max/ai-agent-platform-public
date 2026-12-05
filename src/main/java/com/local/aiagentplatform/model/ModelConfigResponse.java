package com.local.aiagentplatform.model;

public record ModelConfigResponse(
        String id,
        String name,
        String provider,
        String modelName,
        String baseUrl,
        String apiKey,
        boolean enabled
) {
    public static final String API_KEY_MASK = "********";

    public static ModelConfigResponse from(ModelConfig modelConfig) {
        String apiKey = modelConfig.apiKey();
        String maskedApiKey = apiKey == null || apiKey.isBlank() ? "" : API_KEY_MASK;

        return new ModelConfigResponse(
                modelConfig.id(),
                modelConfig.name(),
                modelConfig.provider(),
                modelConfig.modelName(),
                modelConfig.baseUrl(),
                maskedApiKey,
                modelConfig.enabled()
        );
    }
}