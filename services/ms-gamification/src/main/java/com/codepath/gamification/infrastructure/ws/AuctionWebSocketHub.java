package com.codepath.gamification.infrastructure.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuctionWebSocketHub {

    private static final Logger log = LoggerFactory.getLogger(AuctionWebSocketHub.class);

    private final ObjectMapper objectMapper;
    private final Map<UUID, Set<WebSocketSession>> sessionsByCourse = new ConcurrentHashMap<>();
    private final Map<String, Set<UUID>> coursesBySession = new ConcurrentHashMap<>();

    public AuctionWebSocketHub(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void subscribe(WebSocketSession session, UUID courseId) {
        sessionsByCourse.computeIfAbsent(courseId, k -> ConcurrentHashMap.newKeySet()).add(session);
        coursesBySession.computeIfAbsent(session.getId(), k -> ConcurrentHashMap.newKeySet()).add(courseId);
    }

    public void unsubscribeAll(WebSocketSession session) {
        Set<UUID> courses = coursesBySession.remove(session.getId());
        if (courses == null) {
            return;
        }
        for (UUID courseId : courses) {
            Set<WebSocketSession> set = sessionsByCourse.get(courseId);
            if (set != null) {
                set.remove(session);
                if (set.isEmpty()) {
                    sessionsByCourse.remove(courseId);
                }
            }
        }
    }

    public void broadcastCourseUpdate(UUID courseId, Object payload) {
        Set<WebSocketSession> targets = sessionsByCourse.get(courseId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            log.warn("Error serializando evento WS subasta curso {}: {}", courseId, ex.getMessage());
            return;
        }
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession session : targets) {
            if (!session.isOpen()) {
                unsubscribeAll(session);
                continue;
            }
            try {
                synchronized (session) {
                    session.sendMessage(msg);
                }
            } catch (IOException ex) {
                unsubscribeAll(session);
            }
        }
    }
}
