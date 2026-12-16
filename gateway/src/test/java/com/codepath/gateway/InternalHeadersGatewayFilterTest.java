package com.codepath.gateway;

import com.codepath.gateway.filter.AntiSpoofingHeadersFilter;
import com.codepath.gateway.filter.InternalHeadersGatewayFilter;
import com.codepath.gateway.security.SseTicketAuthenticationToken;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InternalHeadersGatewayFilterTest {

    @Test
    void injectsVerifiedUserHeadersAndGatewaySecret() throws Exception {
        String raw = TestJwtSupport.signToken("prof-7", "PROFESOR");
        SignedJWT parsed = SignedJWT.parse(raw);
        Jwt jwt = Jwt.withTokenValue(raw)
                .header("alg", "RS256")
                .subject(parsed.getJWTClaimsSet().getSubject())
                .claim("role", parsed.getJWTClaimsSet().getStringClaim("role"))
                .claim("email", "prof7@codepath.edu.ar")
                .claim("legajo", "PROF-007")
                .build();

        InternalHeadersGatewayFilter filter = new InternalHeadersGatewayFilter("secret-xyz");
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/academic/courses").build());
        AtomicReference<ServerHttpRequest> captured = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            captured.set(ex.getRequest());
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain)
                        .contextWrite(ReactiveSecurityContextHolder.withAuthentication(new JwtAuthenticationToken(jwt))))
                .verifyComplete();

        assertEquals("prof-7", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_ID));
        assertEquals("PROFESOR", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_ROLE));
        assertEquals("prof7@codepath.edu.ar", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_EMAIL));
        assertEquals("PROF-007", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_LEGAJO));
        assertEquals("secret-xyz", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET));
    }

    @Test
    void injectsHeadersForSseTicketAuthenticationToken() {
        SseTicketAuthenticationToken sseAuth = new SseTicketAuthenticationToken(
                "student-99",
                "ALUMNO",
                "alu99@codepath.edu.ar",
                "12345"
        );
        InternalHeadersGatewayFilter filter = new InternalHeadersGatewayFilter("secret-xyz");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/engagement/notifications/stream?ticket=abc").build()
        );
        AtomicReference<ServerHttpRequest> captured = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            captured.set(ex.getRequest());
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain)
                        .contextWrite(ReactiveSecurityContextHolder.withAuthentication(sseAuth)))
                .verifyComplete();

        assertEquals("student-99", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_ID));
        assertEquals("ALUMNO", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_ROLE));
        assertEquals("alu99@codepath.edu.ar", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_EMAIL));
        assertEquals("12345", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_LEGAJO));
        assertEquals("secret-xyz", captured.get().getHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET));
    }
}
