package com.codepath.gateway.filter;

import com.codepath.gateway.security.SseTicketAuthenticationToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Inyecta identidad verificada y secreto interno hacia los microservicios downstream.
 */
@Component
public class InternalHeadersGatewayFilter implements GlobalFilter, Ordered {

    private final String internalSecret;

    public InternalHeadersGatewayFilter(@Value("${app.security.internal-secret}") String internalSecret) {
        this.internalSecret = internalSecret;
    }

    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .flatMap(auth -> {
                    if (auth instanceof JwtAuthenticationToken jwtAuth) {
                        return Mono.just(enrichExchange(
                                exchange,
                                jwtAuth.getToken().getSubject(),
                                jwtAuth.getToken().getClaimAsString("role"),
                                jwtAuth.getToken().getClaimAsString("email"),
                                jwtAuth.getToken().getClaimAsString("legajo")
                        ));
                    }
                    if (auth instanceof SseTicketAuthenticationToken sseAuth) {
                        return Mono.just(enrichExchange(
                                exchange,
                                sseAuth.getUserId(),
                                sseAuth.getRole(),
                                sseAuth.getEmail(),
                                sseAuth.getLegajo()
                        ));
                    }
                    return Mono.empty();
                })
                .defaultIfEmpty(exchange)
                .flatMap(chain::filter);
    }

    private ServerWebExchange enrichExchange(
            ServerWebExchange exchange,
            String userId,
            String role,
            String email,
            String legajo
    ) {
        ServerHttpRequest.Builder reqBuilder = exchange.getRequest().mutate()
                .header(AntiSpoofingHeadersFilter.HEADER_USER_ID, userId != null ? userId : "")
                .header(AntiSpoofingHeadersFilter.HEADER_USER_ROLE, role != null ? role : "")
                .header(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET, internalSecret);
        if (email != null) {
            reqBuilder.header(AntiSpoofingHeadersFilter.HEADER_USER_EMAIL, email);
        }
        if (legajo != null) {
            reqBuilder.header(AntiSpoofingHeadersFilter.HEADER_USER_LEGAJO, legajo);
        }
        return exchange.mutate().request(reqBuilder.build()).build();
    }
}
