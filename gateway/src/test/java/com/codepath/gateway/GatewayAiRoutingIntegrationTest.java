package com.codepath.gateway;

import com.codepath.gateway.filter.AntiSpoofingHeadersFilter;
import com.codepath.gateway.filter.CorrelationIdFilter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtSupport.class)
@TestPropertySource(properties = "management.health.redis.enabled=false")
class GatewayAiRoutingIntegrationTest {

    private static HttpServer mockAiServer;
    private static final AtomicReference<HttpHeadersCapture> lastCapture = new AtomicReference<>();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void registerAiServer(DynamicPropertyRegistry registry) throws IOException {
        mockAiServer = HttpServer.create(new InetSocketAddress(0), 0);
        mockAiServer.createContext("/api/v1/ai/admin/models", exchange -> {
            lastCapture.set(new HttpHeadersCapture(
                    exchange.getRequestHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_ID),
                    exchange.getRequestHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_USER_ROLE),
                    exchange.getRequestHeaders().getFirst(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET),
                    exchange.getRequestHeaders().getFirst(CorrelationIdFilter.HEADER_NAME)
            ));
            byte[] body = "{\"items\":[{\"functionName\":\"TUTOR\"}]}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        mockAiServer.start();
        int mockPort = mockAiServer.getAddress().getPort();
        registry.add("MS_AI_URI", () -> "http://localhost:" + mockPort);
    }

    @AfterAll
    static void stopMockAiServer() {
        if (mockAiServer != null) {
            mockAiServer.stop(0);
        }
    }

    private WebTestClient client() {
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    @Test
    void unauthenticatedAiRequestIsRejectedWith401() {
        client().get()
                .uri("/api/v1/ai/admin/models")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.error").isEqualTo("UNAUTHORIZED");
    }

    @Test
    void authenticatedAiRequestRoutesToMsAiWithInternalHeaders() {
        String adminToken = TestJwtSupport.signToken("11111111-1111-1111-1111-111111111111", "ADMIN");
        String cid = "cid-ai-route-test";

        client().get()
                .uri("/api/v1/ai/admin/models")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .header(CorrelationIdFilter.HEADER_NAME, cid)
                .header(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET, "spoofed-secret")
                .header(AntiSpoofingHeadersFilter.HEADER_USER_ROLE, "ALUMNO")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(CorrelationIdFilter.HEADER_NAME, cid)
                .expectBody()
                .jsonPath("$.items[0].functionName").isEqualTo("TUTOR");

        HttpHeadersCapture captured = lastCapture.get();
        assertThat(captured).isNotNull();
        assertThat(captured.userId()).isEqualTo("11111111-1111-1111-1111-111111111111");
        assertThat(captured.role()).isEqualTo("ADMIN");
        assertThat(captured.gatewaySecret()).isEqualTo("dev_gateway_internal_secret");
        assertThat(captured.correlationId()).isEqualTo(cid);
    }

    private record HttpHeadersCapture(
            String userId,
            String role,
            String gatewaySecret,
            String correlationId
    ) {
    }
}
