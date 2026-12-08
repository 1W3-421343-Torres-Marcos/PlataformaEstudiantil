package com.codepath.gateway.filter;

import com.codepath.gateway.config.CorrelationContextConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.util.context.Context;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Genera o propaga {@code X-Correlation-Id} en headers y en el contexto reactivo.
 */
@Component
public class CorrelationIdFilter implements WebFilter, Ordered {

    public static final String HEADER_NAME = "X-Correlation-Id";
    private static final Pattern VALID_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(HEADER_NAME);
        String correlationId = (incoming != null && VALID_ID.matcher(incoming.trim()).matches())
                ? incoming.trim()
                : UUID.randomUUID().toString();

        exchange.getAttributes().put(CorrelationContextConfig.CORRELATION_ID_KEY, correlationId);
        exchange.getResponse().getHeaders().set(HEADER_NAME, correlationId);

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header(HEADER_NAME, correlationId)
                .build();
        ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();

        return chain.filter(mutatedExchange)
                .doFirst(() -> {
                    try (MDC.MDCCloseable ignored = MDC.putCloseable(CorrelationContextConfig.CORRELATION_ID_KEY, correlationId)) {
                        log.info("Gateway request {} {}", mutatedRequest.getMethod(), mutatedRequest.getURI().getPath());
                    }
                })
                .contextWrite(Context.of(CorrelationContextConfig.CORRELATION_ID_KEY, correlationId));
    }
}
