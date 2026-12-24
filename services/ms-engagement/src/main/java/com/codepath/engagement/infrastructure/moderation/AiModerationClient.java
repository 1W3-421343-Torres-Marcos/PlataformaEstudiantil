package com.codepath.engagement.infrastructure.moderation;

import com.codepath.engagement.domain.service.DomainException;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cliente REST sincrono hacia el Agente Moderador de ms-ai (RF-ENC-07, RF-CHT-09..12).
 */
@Component
public class AiModerationClient {

    public static final String HEADER_GATEWAY_SECRET = "X-Gateway-Secret";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";

    private final RestClient restClient;
    private final String gatewayInternalSecret;

    public AiModerationClient(
            @Value("${app.clients.ai-base-url:http://localhost:8084}") String aiBaseUrl,
            @Value("${app.clients.ai-timeout-ms:4000}") long timeoutMs,
            @Value("${app.security.gateway-internal-secret}") String gatewayInternalSecret
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(Math.min(timeoutMs, 2000)));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(aiBaseUrl)
                .requestFactory(requestFactory)
                .build();
        this.gatewayInternalSecret = gatewayInternalSecret;
    }

    public ModerationResult moderate(String context, String text, UUID courseId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("context", context);
        payload.put("text", text);
        // Anonimato estructural: nunca enviar courseId ni userId para SURVEY_COMMENT.
        if (!"SURVEY_COMMENT".equals(context) && courseId != null) {
            payload.put("courseId", courseId.toString());
        }

        String correlationId = resolveCorrelationId();
        try {
            ModerationResult result = restClient.post()
                    .uri("/api/v1/ai/internal/moderate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HEADER_GATEWAY_SECRET, gatewayInternalSecret)
                    .header(HEADER_CORRELATION_ID, correlationId)
                    .body(payload)
                    .retrieve()
                    .body(ModerationResult.class);
            if (result == null || result.severity() == null) {
                throw DomainException.serviceUnavailable(
                        "MODERATION_SERVICE_UNAVAILABLE",
                        "El servicio de moderacion no devolvio una respuesta valida."
                );
            }
            return result;
        } catch (DomainException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw DomainException.serviceUnavailable(
                    "MODERATION_SERVICE_UNAVAILABLE",
                    "El servicio de moderacion no esta disponible temporalmente."
            );
        }
    }

    private String resolveCorrelationId() {
        String fromMdc = MDC.get("correlationId");
        return StringUtils.hasText(fromMdc) ? fromMdc : UUID.randomUUID().toString();
    }

    public RagAnswerResult askRagAgent(UUID courseId, String question) {
        Map<String, Object> payload = Map.of(
                "courseId", courseId.toString(),
                "question", question
        );
        try {
            RagAnswerResult res = restClient.post()
                    .uri("/api/v1/ai/internal/rag/ask")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HEADER_GATEWAY_SECRET, gatewayInternalSecret)
                    .header(HEADER_CORRELATION_ID, resolveCorrelationId())
                    .body(payload)
                    .retrieve()
                    .body(RagAnswerResult.class);
            if (res == null || res.answer() == null) {
                return new RagAnswerResult("No pude consultar el material del curso en este momento.", List.of());
            }
            return res;
        } catch (RestClientException ex) {
            return new RagAnswerResult("El asistente @agente no esta disponible temporalmente.", List.of());
        }
    }

    public record RagCitation(String documentId, String documentTitle, int chunkIndex, double score) {
    }

    public record RagAnswerResult(String answer, List<RagCitation> citations) {
    }

    public record ModerationResult(
            boolean allowed,
            String severity,
            List<String> categories,
            String userMessageKey
    ) {
    }
}
