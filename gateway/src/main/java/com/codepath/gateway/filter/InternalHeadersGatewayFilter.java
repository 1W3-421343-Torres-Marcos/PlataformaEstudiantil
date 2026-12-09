package com.codepath.gateway.filter;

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
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(auth -> {
                    String userId = auth.getToken().getSubject();
                    String role = auth.getToken().getClaimAsString("role");
                    String email = auth.getToken().getClaimAsString("email");
                    String legajo = auth.getToken().getClaimAsString("legajo");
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
                })
                .defaultIfEmpty(exchange)
                .flatMap(chain::filter);
    }
}
