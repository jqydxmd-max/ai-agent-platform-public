package com.local.aiagentplatform.service;

import tools.jackson.databind.ObjectMapper;
import com.local.aiagentplatform.model.Agent;
import com.local.aiagentplatform.model.MessageRole;
import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.SessionMessage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class ChatCompletionClient {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public ChatCompletionClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public String complete(
            ModelConfig modelConfig,
            Agent speakingAgent,
            List<Agent> participants,
            List<SessionMessage> history) {
        if (modelConfig.modelName() == null || modelConfig.modelName().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "模型配置缺少 modelName"
            );
        }
        if (modelConfig.apiKey() == null || modelConfig.apiKey().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "模型配置缺少 API Key"
            );
        }

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of(
                "role", "system",
                "content", speakingAgent.systemPrompt()
        ));

        for (SessionMessage message : history) {
            if (message.role() == MessageRole.USER) {
                messages.add(Map.of("role", "user", "content", message.content()));
            } else {
                String speakerName = participants.stream()
                        .filter(agent -> agent.id().equals(message.agentId()))
                        .map(Agent::name)
                        .findFirst()
                        .orElse("Agent");
                messages.add(Map.of(
                        "role", "assistant",
                        "content", "[" + speakerName + "]\n" + message.content()
                ));
            }
        }

        Map<String, Object> requestBody = Map.of(
                "model", modelConfig.modelName(),
                "messages", messages,
                "stream", false
        );

        try {
            String body = objectMapper.writeValueAsString(requestBody);
            HttpRequest request = HttpRequest.newBuilder(endpoint(modelConfig.baseUrl()))
                    .timeout(Duration.ofSeconds(90))
                    .header("Authorization", "Bearer " + modelConfig.apiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        httpErrorMessage(response.statusCode())
                );
            }

            CompletionResponse completion = objectMapper.readValue(
                    response.body(),
                    CompletionResponse.class
            );
            if (completion.choices() == null || completion.choices().isEmpty()
                    || completion.choices().get(0).message() == null
                    || completion.choices().get(0).message().content() == null
                    || completion.choices().get(0).message().content().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "模型服务未返回文本内容"
                );
            }
            return completion.choices().get(0).message().content();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "模型调用被中断"
            );
        } catch (HttpTimeoutException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "模型服务响应超时，请检查服务商状态后重试"
            );
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "无法连接模型服务，请检查 API 地址和网络"
            );
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "API 地址格式无效，请检查模型配置"
            );
        }
    }

    private String httpErrorMessage(int statusCode) {
        return switch (statusCode) {
            case 400 -> "模型服务返回 HTTP 400：模型名称或请求格式不正确";
            case 401 -> "模型服务返回 HTTP 401：API Key 无效或未授权";
            case 402 -> "模型服务返回 HTTP 402：账户额度或余额不足";
            case 403 -> "模型服务返回 HTTP 403：账号无权调用此模型";
            case 404 -> "模型服务返回 HTTP 404：接口地址或模型名称不存在";
            case 422 -> "模型服务返回 HTTP 422：模型不接受当前请求内容";
            case 429 -> "模型服务返回 HTTP 429：请求频率过高或额度受限";
            default -> "模型服务返回 HTTP " + statusCode;
        };
    }

    private URI endpoint(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "模型配置缺少 baseUrl");
        }

        String normalized = baseUrl.trim().replaceAll("/+$", "");
        if (normalized.endsWith("/chat/completions")) {
            return URI.create(normalized);
        }
        if (normalized.endsWith("/v1")) {
            return URI.create(normalized + "/chat/completions");
        }
        return URI.create(normalized + "/chat/completions");
    }

    private record CompletionResponse(List<CompletionChoice> choices) {
    }

    private record CompletionChoice(CompletionMessage message) {
    }

    private record CompletionMessage(String content) {
    }
}
