package com.codepath.gateway;

import com.codepath.gateway.config.RateLimitConfig;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import reactor.test.StepVerifier;

import java.net.InetSocketAddress;

class RateLimitKeyResolverTest {

    private final KeyResolver resolver = new RateLimitConfig().userOrIpKeyResolver();

    @Test
    void resolvesIpWhenAnonymous() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/gateway/health")
                .remoteAddress(new InetSocketAddress("10.20.30.40", 54321))
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        StepVerifier.create(resolver.resolve(exchange))
                .expectNext("ip:10.20.30.40")
                .verifyComplete();
    }

    @Test
    void resolvesUserIdWhenAuthenticated() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/academic/courses").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        var auth = new TestingAuthenticationToken("student-99", null);
        auth.setAuthenticated(true);

        StepVerifier.create(resolver.resolve(exchange)
                        .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth)))
                .expectNext("user:student-99")
                .verifyComplete();
    }
}
