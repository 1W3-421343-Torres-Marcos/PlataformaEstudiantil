package com.codepath.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Elimina headers internos confiables enviados por clientes externos para evitar suplantación.
 */
@Component
public class AntiSpoofingHeadersFilter implements WebFilter, Ordered {

    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_USER_ROLE = "X-User-Role";
    public static final String HEADER_USER_EMAIL = "X-User-Email";
    public static final String HEADER_USER_LEGAJO = "X-User-Legajo";
    public static final String HEADER_GATEWAY_SECRET = "X-Gateway-Secret";

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest sanitized = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(HEADER_USER_ID);
                    headers.remove(HEADER_USER_ROLE);
                    headers.remove(HEADER_USER_EMAIL);
                    headers.remove(HEADER_USER_LEGAJO);
                    headers.remove(HEADER_GATEWAY_SECRET);
                })
                .build();
        return chain.filter(exchange.mutate().request(sanitized).build());
    }
}
