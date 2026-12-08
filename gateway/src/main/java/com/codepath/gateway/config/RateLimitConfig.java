package com.codepath.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * Resuelve la clave de rate-limiting en Redis usando {@code sub} autenticado o la IP cliente.
 */
@Configuration
public class RateLimitConfig {

    @Bean
    public KeyResolver userOrIpKeyResolver() {
        return exchange -> ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .filter(auth -> auth != null && auth.isAuthenticated() && StringUtils.hasText(auth.getName()))
                .map(auth -> "user:" + auth.getName())
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
                    if (StringUtils.hasText(forwarded)) {
                        return "ip:" + forwarded.split(",")[0].trim();
                    }
                    InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
                    String ip = (remote != null && remote.getAddress() != null)
                            ? remote.getAddress().getHostAddress()
                            : "unknown";
                    return "ip:" + ip;
                }));
    }
}
