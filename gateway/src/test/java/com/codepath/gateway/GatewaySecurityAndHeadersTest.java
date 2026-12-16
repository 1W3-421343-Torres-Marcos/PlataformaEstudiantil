package com.codepath.gateway;

import com.codepath.gateway.filter.AntiSpoofingHeadersFilter;
import com.codepath.gateway.filter.CorrelationIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtSupport.class)
@TestPropertySource(properties = "management.health.redis.enabled=false")
class GatewaySecurityAndHeadersTest {

    @LocalServerPort
    private int port;

    @Autowired
    private RouteLocator routeLocator;

    private WebTestClient client() {
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    @Test
    void publicHealthGeneratesAndPropagatesCorrelationId() {
        String customCid = "cid-f02-test-001";
        client().get()
                .uri("/api/v1/gateway/health")
                .header(CorrelationIdFilter.HEADER_NAME, customCid)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(CorrelationIdFilter.HEADER_NAME, customCid)
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.correlationId").isEqualTo(customCid);
    }

    @Test
    void protectedEndpointRejectsMissingOrInvalidJwtWith401Json() {
        String customCid = "cid-unauth-401";
        client().get()
                .uri("/api/v1/gateway/ping-auth")
                .header(CorrelationIdFilter.HEADER_NAME, customCid)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(CorrelationIdFilter.HEADER_NAME, customCid)
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.error").isEqualTo("UNAUTHORIZED")
                .jsonPath("$.correlationId").isEqualTo(customCid);

        client().get()
                .uri("/api/v1/gateway/ping-auth")
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void protectedEndpointAcceptsValidRs256JwtAndStripsSpoofedHeaders() {
        String token = TestJwtSupport.signToken("user-42", "PROFESOR");
        client().get()
                .uri("/api/v1/gateway/ping-auth")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(AntiSpoofingHeadersFilter.HEADER_USER_ID, "spoofed-id")
                .header(AntiSpoofingHeadersFilter.HEADER_USER_ROLE, "ADMIN")
                .header(AntiSpoofingHeadersFilter.HEADER_GATEWAY_SECRET, "fake-secret")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists(CorrelationIdFilter.HEADER_NAME)
                .expectBody()
                .jsonPath("$.status").isEqualTo("AUTHENTICATED")
                .jsonPath("$.userId").isEqualTo("user-42")
                .jsonPath("$.role").isEqualTo("PROFESOR")
                .jsonPath("$.spoofedHeaderPresent").isEqualTo(false);
    }

    @Test
    void corsExposesCorrelationIdForFrontendOrigin() {
        client().get()
                .uri("/api/v1/gateway/health")
                .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200")
                .expectHeader().value(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString(CorrelationIdFilter.HEADER_NAME));
    }

    @Test
    void actuatorHealthHidesDetailsByDefault() {
        client().get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components").doesNotExist();
    }

    @Test
    void configuresGamificationAcademicAiAndEngagementRoutes() {
        List<Route> routes = routeLocator.getRoutes()
                .collectList()
                .block();
        assertThat(routes).isNotNull();
        List<String> routeIds = routes.stream().map(Route::getId).toList();
        assertThat(routeIds).contains("ms-academic", "ms-gamification", "ms-ai", "ms-engagement", "ms-engagement-sse");

        Route aiRoute = routes.stream()
                .filter(r -> "ms-ai".equals(r.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(aiRoute.getUri().toString()).contains("8084");

        Route engagementRoute = routes.stream()
                .filter(r -> "ms-engagement".equals(r.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(engagementRoute.getUri().toString()).contains("8085");

        Route engagementSseRoute = routes.stream()
                .filter(r -> "ms-engagement-sse".equals(r.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(engagementSseRoute.getUri().toString()).contains("8085");
    }

    @Test
    void internalEndpointsAreBlockedEvenWithAdminJwt() {
        String adminToken = TestJwtSupport.signToken("admin-1", "ADMIN");
        client().get()
                .uri("/api/v1/gamification/internal/courses/11111111-1111-1111-1111-111111111111/closure-status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.error").isEqualTo("FORBIDDEN");

        client().get()
                .uri("/api/v1/ai/internal/courses/11111111-1111-1111-1111-111111111111/calibration-status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.error").isEqualTo("FORBIDDEN");

        client().get()
                .uri("/api/v1/ai/internal/courses/11111111-1111-1111-1111-111111111111/deferred-scores/pending")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.error").isEqualTo("FORBIDDEN");

        client().get()
                .uri("/api/v1/engagement/internal/ping")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.error").isEqualTo("FORBIDDEN");

        client().get()
                .uri("/internal/ping")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden();
    }
}
