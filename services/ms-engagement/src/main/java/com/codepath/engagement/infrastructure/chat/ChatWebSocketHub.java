package com.codepath.engagement.infrastructure.chat;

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
public class ChatWebSocketHub {

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHub.class);

    private final ObjectMapper objectMapper;
    private final Map<UUID, Set<WebSocketSession>> sessionsByChannel = new ConcurrentHashMap<>();
    private final Map<String, Set<UUID>> channelsBySession = new ConcurrentHashMap<>();

    public ChatWebSocketHub(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void subscribe(WebSocketSession session, UUID channelId) {
        sessionsByChannel.computeIfAbsent(channelId, k -> ConcurrentHashMap.newKeySet()).add(session);
        channelsBySession.computeIfAbsent(session.getId(), k -> ConcurrentHashMap.newKeySet()).add(channelId);
    }

    public void unsubscribeAll(WebSocketSession session) {
        Set<UUID> subscribed = channelsBySession.remove(session.getId());
        if (subscribed == null) {
            return;
        }
        for (UUID channelId : subscribed) {
            Set<WebSocketSession> set = sessionsByChannel.get(channelId);
            if (set != null) {
                set.remove(session);
                if (set.isEmpty()) {
                    sessionsByChannel.remove(channelId);
                }
            }
        }
    }

    public void broadcastMessage(UUID channelId, Object eventPayload) {
        Set<WebSocketSession> targets = sessionsByChannel.get(channelId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(eventPayload);
        } catch (Exception ex) {
            log.warn("No se pudo serializar mensaje WS para canal {}: {}", channelId, ex.getMessage());
            return;
        }
        TextMessage textMessage = new TextMessage(json);
        for (WebSocketSession session : targets) {
            if (!session.isOpen()) {
                unsubscribeAll(session);
                continue;
            }
            try {
                synchronized (session) {
                    session.sendMessage(textMessage);
                }
            } catch (IOException ex) {
                log.debug("Cerrando sesion WS fallida {}: {}", session.getId(), ex.getMessage());
                unsubscribeAll(session);
            }
        }
    }
}
