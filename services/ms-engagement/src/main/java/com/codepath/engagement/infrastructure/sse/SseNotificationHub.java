package com.codepath.engagement.infrastructure.sse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hub SSE en memoria por usuario con heartbeat periodico y limpieza automatica de emisores caidos.
 */
@Component
public class SseNotificationHub {

    private static final Logger log = LoggerFactory.getLogger(SseNotificationHub.class);

    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByUser = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID userId, long initialUnreadCount) {
        SseEmitter emitter = new SseEmitter(0L);
        CopyOnWriteArrayList<SseEmitter> userEmitters =
                emittersByUser.computeIfAbsent(userId, ignored -> new CopyOnWriteArrayList<>());
        userEmitters.add(emitter);

        Runnable cleanup = () -> removeEmitter(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("unread-count")
                    .data(Map.of("unreadCount", initialUnreadCount), MediaType.APPLICATION_JSON));
        } catch (Exception ex) {
            removeEmitter(userId, emitter);
        }
        return emitter;
    }

    public void pushNotification(UUID userId, Object notificationView, long unreadCount) {
        List<SseEmitter> list = emittersByUser.get(userId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event()
                        .name("notification")
                        .data(notificationView, MediaType.APPLICATION_JSON));
                emitter.send(SseEmitter.event()
                        .name("unread-count")
                        .data(Map.of("unreadCount", unreadCount), MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                log.debug("Removiendo emisor SSE desconectado para userId={}", userId);
                removeEmitter(userId, emitter);
            }
        }
    }

    public void pushUnreadCount(UUID userId, long unreadCount) {
        List<SseEmitter> list = emittersByUser.get(userId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event()
                        .name("unread-count")
                        .data(Map.of("unreadCount", unreadCount), MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                removeEmitter(userId, emitter);
            }
        }
    }

    @Scheduled(fixedDelayString = "${app.sse.heartbeat-interval-ms:20000}")
    public void sendHeartbeat() {
        emittersByUser.forEach((userId, list) -> {
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event()
                            .name("heartbeat")
                            .data("ping"));
                } catch (Exception ex) {
                    removeEmitter(userId, emitter);
                }
            }
        });
    }

    public int activeConnectionCount(UUID userId) {
        List<SseEmitter> list = emittersByUser.get(userId);
        return list == null ? 0 : list.size();
    }

    private void removeEmitter(UUID userId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByUser.get(userId);
        if (list == null) {
            return;
        }
        list.remove(emitter);
        if (list.isEmpty()) {
            emittersByUser.remove(userId, list);
        }
    }
}
