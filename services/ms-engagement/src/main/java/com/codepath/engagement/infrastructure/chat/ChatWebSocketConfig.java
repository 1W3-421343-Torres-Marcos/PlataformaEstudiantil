package com.codepath.engagement.infrastructure.chat;

import com.codepath.engagement.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

@Configuration
@EnableWebSocket
public class ChatWebSocketConfig implements WebSocketConfigurer {

    private final ChatWebSocketHub hub;
    private final ObjectMapper objectMapper;
    private final byte[] expectedSecretBytes;

    public ChatWebSocketConfig(
            ChatWebSocketHub hub,
            ObjectMapper objectMapper,
            @Value("${app.security.gateway-internal-secret}") String gatewayInternalSecret
    ) {
        this.hub = hub;
        this.objectMapper = objectMapper;
        this.expectedSecretBytes = gatewayInternalSecret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(new ChatSocketHandler(hub, objectMapper), "/ws/chat")
                .addInterceptors(new GatewayHandshakeInterceptor(expectedSecretBytes))
                .setAllowedOriginPatterns("*");
    }

    static class GatewayHandshakeInterceptor implements HandshakeInterceptor {

        private final byte[] expectedSecretBytes;

        GatewayHandshakeInterceptor(byte[] expectedSecretBytes) {
            this.expectedSecretBytes = expectedSecretBytes;
        }

        @Override
        public boolean beforeHandshake(
                ServerHttpRequest request,
                ServerHttpResponse response,
                WebSocketHandler wsHandler,
                Map<String, Object> attributes
        ) {
            String providedSecret = request.getHeaders().getFirst(GatewayAuthFilter.HEADER_GATEWAY_SECRET);
            if (!StringUtils.hasText(providedSecret) || !MessageDigest.isEqual(
                    expectedSecretBytes, providedSecret.getBytes(StandardCharsets.UTF_8))) {
                return false;
            }
            String userId = request.getHeaders().getFirst(GatewayAuthFilter.HEADER_USER_ID);
            String role = request.getHeaders().getFirst(GatewayAuthFilter.HEADER_USER_ROLE);
            if (!StringUtils.hasText(userId) || !StringUtils.hasText(role)) {
                return false;
            }
            attributes.put("userId", userId.trim());
            attributes.put("role", role.trim().toUpperCase());
            return true;
        }

        @Override
        public void afterHandshake(
                ServerHttpRequest request,
                ServerHttpResponse response,
                WebSocketHandler wsHandler,
                Exception exception
        ) {
            // Sin accion adicional
        }
    }

    static class ChatSocketHandler extends TextWebSocketHandler {

        private final ChatWebSocketHub hub;
        private final ObjectMapper objectMapper;

        ChatSocketHandler(ChatWebSocketHub hub, ObjectMapper objectMapper) {
            this.hub = hub;
            this.objectMapper = objectMapper;
        }

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
            JsonNode node = objectMapper.readTree(message.getPayload());
            String type = node.path("type").asText("");
            if ("SUBSCRIBE".equalsIgnoreCase(type)) {
                String rawChannelId = node.path("channelId").asText("");
                if (StringUtils.hasText(rawChannelId)) {
                    hub.subscribe(session, UUID.fromString(rawChannelId.trim()));
                }
            }
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            hub.unsubscribeAll(session);
        }
    }
}
