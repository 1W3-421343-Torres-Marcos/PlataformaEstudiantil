package com.codepath.gateway.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Autentica conexiones SSE EventSource mediante ticket efimero de un solo uso (GETDEL en Redis).
 * Solo aplica a GET /api/v1/engagement/notifications/stream cuando no viene Authorization Bearer.
 */
public class SseTicketAuthenticationWebFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(SseTicketAuthenticationWebFilter.class);
    public static final String SSE_STREAM_PATH = "/api/v1/engagement/notifications/stream";
    public static final String WS_CHAT_PATH = "/ws/chat";
    public static final String WS_AUCTIONS_PATH = "/ws/auctions";
    public static final String TICKET_PARAM = "ticket";
    public static final String TICKET_KEY_PREFIX = "sse:ticket:";
    public static final String WS_TICKET_KEY_PREFIX = "ws:ticket:";

    private final ReactiveStringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public SseTicketAuthenticationWebFilter(ReactiveStringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String keyPrefix = resolveTicketKeyPrefix(exchange);
        if (redisTemplate == null || keyPrefix == null) {
            return chain.filter(exchange);
        }

        String ticket = exchange.getRequest().getQueryParams().getFirst(TICKET_PARAM);
        if (ticket == null || ticket.isBlank() || ticket.length() > 128) {
            return chain.filter(exchange);
        }

        return redisTemplate.opsForValue().getAndDelete(keyPrefix + ticket.trim())
                .flatMap(payload -> Mono.justOrEmpty(parseTicket(payload)))
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .onErrorResume(ex -> {
                    log.warn("Error validando ticket SSE en Redis: {}", ex.getMessage());
                    return Mono.just(Optional.empty());
                })
                .flatMap(optAuth -> {
                    if (optAuth.isPresent()) {
                        return chain.filter(exchange)
                                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(optAuth.get()));
                    }
                    return chain.filter(exchange);
                });
    }

    private String resolveTicketKeyPrefix(ServerWebExchange exchange) {
        if (!HttpMethod.GET.equals(exchange.getRequest().getMethod())) {
            return null;
        }
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && !authHeader.isBlank()) {
            return null;
        }
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (SSE_STREAM_PATH.equals(path)) {
            return TICKET_KEY_PREFIX;
        }
        if (WS_CHAT_PATH.equals(path) || path.startsWith(WS_CHAT_PATH + "/")
                || WS_AUCTIONS_PATH.equals(path) || path.startsWith(WS_AUCTIONS_PATH + "/")) {
            return WS_TICKET_KEY_PREFIX;
        }
        return null;
    }

    private Optional<SseTicketAuthenticationToken> parseTicket(String jsonPayload) {
        if (jsonPayload == null || jsonPayload.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode node = objectMapper.readTree(jsonPayload);
            String userId = textOrNull(node, "user_id");
            if (userId == null) {
                userId = textOrNull(node, "userId");
            }
            if (userId == null) {
                return Optional.empty();
            }
            String role = textOrNull(node, "role");
            String email = textOrNull(node, "email");
            String legajo = textOrNull(node, "legajo");
            return Optional.of(new SseTicketAuthenticationToken(userId, role, email, legajo));
        } catch (Exception ex) {
            log.warn("Payload invalido de ticket SSE en Redis: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            return null;
        }
        String val = child.asText();
        return val == null || val.isBlank() ? null : val;
    }
}
