package com.codepath.academic.infrastructure.client;

import com.codepath.academic.domain.port.GamificationClosureGateway;
import com.codepath.academic.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.UUID;

/**
 * Cliente HTTP fail-closed hacia ms-gamification para validar confirmacion de estados academicos finales.
 */
@Component
@Profile("!dev-f1-stub")
public class RestGamificationClosureGateway implements GamificationClosureGateway {

    private static final Logger log = LoggerFactory.getLogger(RestGamificationClosureGateway.class);

    private final RestClient restClient;
    private final String internalSecret;

    public RestGamificationClosureGateway(
            @Value("${app.clients.ms-gamification-base-url:http://localhost:8083}") String baseUrl,
            @Value("${app.clients.timeout-ms:3000}") int timeoutMs,
            @Value("${app.security.gateway-internal-secret}") String internalSecret
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
        this.internalSecret = internalSecret;
    }

    @Override
    public boolean areFinalGradesConfirmed(UUID courseId) {
        try {
            ClosureStatusResponse response = restClient.get()
                    .uri("/api/v1/gamification/internal/courses/{courseId}/closure-status", courseId)
                    .header(GatewayAuthFilter.HEADER_GATEWAY_SECRET, internalSecret)
                    .header(GatewayAuthFilter.HEADER_CORRELATION_ID, correlationOrRandom())
                    .retrieve()
                    .body(ClosureStatusResponse.class);
            return response != null && response.confirmed();
        } catch (Exception ex) {
            log.warn("Hook bloqueante ms-gamification closure-status fallo (fail-closed) courseId={}: {}", courseId, ex.getMessage());
            return false;
        }
    }

    private String correlationOrRandom() {
        String cid = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        return cid != null ? cid : UUID.randomUUID().toString();
    }

    public record ClosureStatusResponse(boolean confirmed) {
    }
}
