package com.codepath.gateway;

import com.codepath.gateway.security.SseTicketAuthenticationToken;
import com.codepath.gateway.security.SseTicketAuthenticationWebFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SseTicketAuthenticationWebFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void consumesTicketWithGetAndDeleteOnceAndSetsAuthentication() {
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete("sse:ticket:tkt-123"))
                .thenReturn(Mono.just("{\"user_id\":\"u-42\",\"role\":\"ALUMNO\",\"email\":\"alu@codepath.edu.ar\",\"legajo\":\"A-100\"}"));

        SseTicketAuthenticationWebFilter filter = new SseTicketAuthenticationWebFilter(redisTemplate, objectMapper);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/engagement/notifications/stream?ticket=tkt-123").build()
        );

        AtomicInteger calls = new AtomicInteger();
        AtomicReference<Authentication> capturedAuth = new AtomicReference<>();
        WebFilterChain chain = ex -> {
            calls.incrementAndGet();
            return ReactiveSecurityContextHolder.getContext()
                    .map(SecurityContext::getAuthentication)
                    .doOnNext(capturedAuth::set)
                    .then();
        };

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        verify(ops).getAndDelete("sse:ticket:tkt-123");
        assertEquals(1, calls.get());
        SseTicketAuthenticationToken token = assertInstanceOf(SseTicketAuthenticationToken.class, capturedAuth.get());
        assertEquals("u-42", token.getUserId());
        assertEquals("ALUMNO", token.getRole());
        assertEquals("alu@codepath.edu.ar", token.getEmail());
        assertEquals("A-100", token.getLegajo());
    }

    @Test
    @SuppressWarnings("unchecked")
    void expiredOrMissingTicketPassesOnceWithoutAuthentication() {
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete("sse:ticket:missing")).thenReturn(Mono.empty());

        SseTicketAuthenticationWebFilter filter = new SseTicketAuthenticationWebFilter(redisTemplate, objectMapper);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/engagement/notifications/stream?ticket=missing").build()
        );

        AtomicInteger calls = new AtomicInteger();
        AtomicReference<Authentication> capturedAuth = new AtomicReference<>();
        WebFilterChain chain = ex -> {
            calls.incrementAndGet();
            return ReactiveSecurityContextHolder.getContext()
                    .map(SecurityContext::getAuthentication)
                    .doOnNext(capturedAuth::set)
                    .then();
        };

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        verify(ops).getAndDelete("sse:ticket:missing");
        assertEquals(1, calls.get());
        assertNull(capturedAuth.get());
    }

    @Test
    void ignoresOtherPathsAndRequestsWithAuthorizationHeader() {
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        SseTicketAuthenticationWebFilter filter = new SseTicketAuthenticationWebFilter(redisTemplate, objectMapper);

        MockServerWebExchange otherPath = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/engagement/notifications?ticket=tkt-123").build()
        );
        MockServerWebExchange withBearer = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/engagement/notifications/stream?ticket=tkt-123")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer abc")
                        .build()
        );

        WebFilterChain noop = ex -> Mono.empty();
        StepVerifier.create(filter.filter(otherPath, noop)).verifyComplete();
        StepVerifier.create(filter.filter(withBearer, noop)).verifyComplete();

        verifyNoInteractions(redisTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void consumesWsChatTicketWithGetAndDeleteOnceAndSetsAuthentication() {
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete("ws:ticket:ws-999"))
                .thenReturn(Mono.just("{\"user_id\":\"u-99\",\"role\":\"PROFESOR\",\"email\":\"prof@codepath.edu.ar\"}"));

        SseTicketAuthenticationWebFilter filter = new SseTicketAuthenticationWebFilter(redisTemplate, objectMapper);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/ws/chat?ticket=ws-999").build()
        );

        AtomicInteger calls = new AtomicInteger();
        AtomicReference<Authentication> capturedAuth = new AtomicReference<>();
        WebFilterChain chain = ex -> {
            calls.incrementAndGet();
            return ReactiveSecurityContextHolder.getContext()
                    .map(SecurityContext::getAuthentication)
                    .doOnNext(capturedAuth::set)
                    .then();
        };

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        verify(ops).getAndDelete("ws:ticket:ws-999");
        assertEquals(1, calls.get());
        SseTicketAuthenticationToken token = assertInstanceOf(SseTicketAuthenticationToken.class, capturedAuth.get());
        assertEquals("u-99", token.getUserId());
        assertEquals("PROFESOR", token.getRole());
    }

    @Test
    @SuppressWarnings("unchecked")
    void consumesWsAuctionsTicketWithGetAndDeleteOnceAndSetsAuthentication() {
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete("ws:ticket:auc-77"))
                .thenReturn(Mono.just("{\"user_id\":\"u-77\",\"role\":\"ALUMNO\"}"));

        SseTicketAuthenticationWebFilter filter = new SseTicketAuthenticationWebFilter(redisTemplate, objectMapper);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/ws/auctions?ticket=auc-77").build()
        );

        AtomicReference<Authentication> capturedAuth = new AtomicReference<>();
        WebFilterChain chain = ex -> ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .doOnNext(capturedAuth::set)
                .then();

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        verify(ops).getAndDelete("ws:ticket:auc-77");
        SseTicketAuthenticationToken token = assertInstanceOf(SseTicketAuthenticationToken.class, capturedAuth.get());
        assertEquals("u-77", token.getUserId());
        assertEquals("ALUMNO", token.getRole());
    }
}
