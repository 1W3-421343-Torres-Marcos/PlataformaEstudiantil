package com.codepath.academic.infrastructure.client;

import com.codepath.academic.security.GatewayAuthFilter;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cliente HTTP interno hacia ms-ai para generar desafios personalizados de practica (RF-DES-05).
 */
@Component
public class AiChallengeGeneratorClient {

    private final RestClient restClient;
    private final String internalSecret;

    public AiChallengeGeneratorClient(
            @Value("${app.clients.ms-ai-base-url:http://localhost:8084}") String baseUrl,
            @Value("${app.clients.timeout-ms:5000}") int timeoutMs,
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

    public GeneratedChallengePayload generate(
            UUID courseId,
            UUID studentUserId,
            String topic,
            String aiDifficulty,
            String language
    ) {
        Map<String, Object> body = Map.of(
                "courseId", courseId.toString(),
                "studentUserId", studentUserId.toString(),
                "topic", topic,
                "difficulty", aiDifficulty,
                "language", language
        );
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        GeneratedChallengePayload response = restClient.post()
                .uri("/api/v1/ai/internal/generator/challenge")
                .header(GatewayAuthFilter.HEADER_GATEWAY_SECRET, internalSecret)
                .header(GatewayAuthFilter.HEADER_CORRELATION_ID,
                        correlationId != null ? correlationId : UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(GeneratedChallengePayload.class);
        if (response == null || response.title() == null || response.statement() == null) {
            throw new IllegalStateException("ms-ai devolvio un desafio generado invalido.");
        }
        return response;
    }

    public record GeneratedChallengePayload(
            String generationId,
            String title,
            String statement,
            String difficulty,
            String language,
            String starterCode,
            String testInput,
            String expectedOutput,
            List<String> hints,
            String modelUsed,
            String modelVersion,
            boolean antiLeakApplied
    ) {
    }
}
