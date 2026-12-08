package com.codepath.gateway;

import com.codepath.gateway.filter.AntiSpoofingHeadersFilter;
import com.codepath.gateway.filter.CorrelationIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.hamcrest.Matchers.containsString;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtSupport.class)
@TestPropertySource(properties = "management.health.redis.enabled=false")
class GatewaySecurityAndHeadersTest {

    @LocalServerPort
    private int port;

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
}
