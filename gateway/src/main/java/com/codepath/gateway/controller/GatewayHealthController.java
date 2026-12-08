package com.codepath.gateway.controller;

import com.codepath.gateway.config.CorrelationContextConfig;
import com.codepath.gateway.filter.AntiSpoofingHeadersFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Endpoints locales del Gateway para health público y verificación de borde JWT/headers.
 */
@RestController
@RequestMapping("/api/v1/gateway")
public class GatewayHealthController {

    @GetMapping("/health")
    public Mono<Map<String, Object>> health(ServerWebExchange exchange) {
        String correlationId = exchange.getAttributeOrDefault(CorrelationContextConfig.CORRELATION_ID_KEY, "");
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "UP");
        response.put("service", "codepath-gateway");
        response.put("correlationId", correlationId);
        return Mono.just(response);
    }

    @GetMapping("/ping-auth")
    public Mono<Map<String, Object>> pingAuth(@AuthenticationPrincipal Jwt jwt, ServerWebExchange exchange) {
        String correlationId = exchange.getAttributeOrDefault(CorrelationContextConfig.CORRELATION_ID_KEY, "");
        HttpHeaders headers = exchange.getRequest().getHeaders();
        boolean spoofedHeaderPresent = headers.containsKey(AntiSpoofingHeadersFilter.HEADER_USER_ID)
                || headers.containsKey(AntiSpoofingHeadersFilter.HEADER_USER_ROLE)
                || headers.containsKey(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "AUTHENTICATED");
        response.put("userId", jwt != null ? jwt.getSubject() : null);
        response.put("role", jwt != null ? jwt.getClaimAsString("role") : null);
        response.put("correlationId", correlationId);
        response.put("spoofedHeaderPresent", spoofedHeaderPresent);
        return Mono.just(response);
    }
}
