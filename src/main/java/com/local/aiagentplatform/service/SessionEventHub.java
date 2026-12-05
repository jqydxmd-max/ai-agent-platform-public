package com.local.aiagentplatform.service;

import com.local.aiagentplatform.model.SessionMessage;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class SessionEventHub {

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> emitters =
            new ConcurrentHashMap<>();

    public SseEmitter subscribe(String sessionId) {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.computeIfAbsent(sessionId, ignored -> new CopyOnWriteArrayList<>())
                .add(emitter);

        emitter.onCompletion(() -> remove(sessionId, emitter));
        emitter.onTimeout(() -> {
            remove(sessionId, emitter);
            emitter.complete();
        });
        emitter.onError(error -> remove(sessionId, emitter));

        try {
            emitter.send(SseEmitter.event()
                    .name("session.connected")
                    .data(Map.of("sessionId", sessionId)));
        } catch (IOException | IllegalStateException e) {
            remove(sessionId, emitter);
            emitter.completeWithError(e);
        }

        return emitter;
    }

    public void publish(SessionMessage message) {
        CopyOnWriteArrayList<SseEmitter> subscribers = emitters.get(message.sessionId());
        if (subscribers == null) {
            return;
        }

        for (SseEmitter emitter : subscribers) {
            try {
                emitter.send(SseEmitter.event()
                        .id(Long.toString(message.sequence()))
                        .name("message.created")
                        .data(message));
            } catch (IOException | IllegalStateException e) {
                remove(message.sessionId(), emitter);
                emitter.completeWithError(e);
            }
        }
    }

    public void publishEvent(String sessionId, String eventName, Object data) {
        CopyOnWriteArrayList<SseEmitter> subscribers = emitters.get(sessionId);
        if (subscribers == null) {
            return;
        }

        for (SseEmitter emitter : subscribers) {
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(data));
            } catch (IOException | IllegalStateException e) {
                remove(sessionId, emitter);
                emitter.completeWithError(e);
            }
        }
    }

    public void closeSession(String sessionId) {
        CopyOnWriteArrayList<SseEmitter> subscribers = emitters.remove(sessionId);
        if (subscribers != null) {
            subscribers.forEach(SseEmitter::complete);
        }
    }

    private void remove(String sessionId, SseEmitter emitter) {
        emitters.computeIfPresent(sessionId, (ignored, subscribers) -> {
            subscribers.remove(emitter);
            return subscribers.isEmpty() ? null : subscribers;
        });
    }
}
