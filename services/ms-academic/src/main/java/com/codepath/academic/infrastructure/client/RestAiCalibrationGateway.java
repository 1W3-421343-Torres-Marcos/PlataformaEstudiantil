package com.codepath.academic.infrastructure.client;

import com.codepath.academic.domain.port.AiCalibrationGateway;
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
 * Cliente HTTP fail-closed hacia ms-ai (sin override ni de ADMIN).
 */
@Component
@Profile("!dev-f1-stub & !dev-f2-no-ai")
public class RestAiCalibrationGateway implements AiCalibrationGateway {

    private static final Logger log = LoggerFactory.getLogger(RestAiCalibrationGateway.class);

    private final RestClient restClient;
    private final String internalSecret;

    public RestAiCalibrationGateway(
            @Value("${app.clients.ms-ai-base-url:http://localhost:8084}") String baseUrl,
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
    public boolean isCalibrationApproved(UUID courseId) {
        try {
            CalibrationStatusResponse response = restClient.get()
                    .uri("/api/v1/ai/internal/courses/{courseId}/calibration-status", courseId)
                    .header(GatewayAuthFilter.HEADER_GATEWAY_SECRET, internalSecret)
                    .header(GatewayAuthFilter.HEADER_CORRELATION_ID, correlationOrRandom())
                    .retrieve()
                    .body(CalibrationStatusResponse.class);
            return response != null && response.approved();
        } catch (Exception ex) {
            log.warn("Hook bloqueante ms-ai calibration-status fallo (fail-closed) courseId={}: {}", courseId, ex.getMessage());
            return false;
        }
    }

    @Override
    public boolean hasPendingDeferredScores(UUID courseId) {
        try {
            DeferredScoresResponse response = restClient.get()
                    .uri("/api/v1/ai/internal/courses/{courseId}/deferred-scores/pending", courseId)
                    .header(GatewayAuthFilter.HEADER_GATEWAY_SECRET, internalSecret)
                    .header(GatewayAuthFilter.HEADER_CORRELATION_ID, correlationOrRandom())
                    .retrieve()
                    .body(DeferredScoresResponse.class);
            return response == null || response.hasPending() || response.pendingCount() > 0;
        } catch (Exception ex) {
            log.warn("Hook bloqueante ms-ai deferred-scores fallo (fail-closed) courseId={}: {}", courseId, ex.getMessage());
            return true;
        }
    }

    private String correlationOrRandom() {
        String cid = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        return cid != null ? cid : UUID.randomUUID().toString();
    }

    public record CalibrationStatusResponse(boolean approved) {
    }

    public record DeferredScoresResponse(boolean hasPending, long pendingCount) {
    }
}
