package com.docassistant.ingestion;

import com.docassistant.dto.Dtos.DocumentResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;


@Component
public class ProgressBroadcaster {

    private final Map<UUID, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID workspaceId) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        emitters.computeIfAbsent(workspaceId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        Runnable cleanup = () -> remove(workspaceId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());
        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of("ok", true), MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            cleanup.run();
        }
        return emitter;
    }

    public void publish(UUID workspaceId, DocumentResponse document) {
        List<SseEmitter> list = emitters.get(workspaceId);
        if (list == null) return;
        for (SseEmitter emitter : list) {
            try {
                synchronized (emitter) {
                    emitter.send(SseEmitter.event().name("progress").data(document, MediaType.APPLICATION_JSON));
                }
            } catch (Exception e) {
                remove(workspaceId, emitter);
            }
        }
    }

    private void remove(UUID workspaceId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(workspaceId);
        if (list != null) list.remove(emitter);
    }
}
