package com.codepath.iam;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.domain.service.GlobalParameterService;
import com.codepath.iam.messaging.EventEnvelope;
import com.codepath.iam.messaging.IamEventPublisher;
import com.codepath.iam.security.GatewayAuthFilter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class GlobalParameterAndAuditIntegrationTest extends AbstractIamIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    UserRepository userRepository;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Test
    void lists18GlobalParametersFromDbAndCachesInRedis() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        HttpHeaders headers = internalHeaders(root.getId(), Role.PROFESOR);

        ResponseEntity<List> listResp = restTemplate.exchange(
                "/api/v1/iam/parameters",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                List.class
        );
        assertThat(listResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listResp.getBody()).hasSize(18);
        assertThat(redisTemplate.hasKey(GlobalParameterService.CACHE_KEY_ALL)).isTrue();

        ResponseEntity<Map> par08Resp = restTemplate.exchange(
                "/api/v1/iam/parameters/PAR-08",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                Map.class
        );
        assertThat(par08Resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(par08Resp.getBody()).containsEntry("value", 500);
        assertThat(redisTemplate.hasKey(GlobalParameterService.CACHE_KEY_PREFIX + "PAR-08")).isTrue();
    }

    @Test
    void adminUpdatesParameterInvalidatesRedisPublishesEventAndRecordsForwardOnlyHistoryAndAudit() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        HttpHeaders profHeaders = internalHeaders(root.getId(), Role.PROFESOR);
        profHeaders.setContentType(MediaType.APPLICATION_JSON);

        // PROFESOR rechazado (403)
        ResponseEntity<Map> profUpdate = restTemplate.exchange(
                "/api/v1/iam/admin/parameters/PAR-08",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("value", 750), profHeaders),
                Map.class
        );
        assertThat(profUpdate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        HttpHeaders adminHeaders = internalHeaders(root.getId(), Role.ADMIN);
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);

        // Primero poblamos cache Redis de PAR-08 y all
        restTemplate.exchange("/api/v1/iam/parameters", HttpMethod.GET, new HttpEntity<>(adminHeaders), List.class);
        restTemplate.exchange("/api/v1/iam/parameters/PAR-08", HttpMethod.GET, new HttpEntity<>(adminHeaders), Map.class);
        assertThat(redisTemplate.hasKey(GlobalParameterService.CACHE_KEY_PREFIX + "PAR-08")).isTrue();

        // Valor invalido rechazado (PAR-11 porcentaje > 100)
        ResponseEntity<Map> invalidPct = restTemplate.exchange(
                "/api/v1/iam/admin/parameters/PAR-11",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("value", 150), adminHeaders),
                Map.class
        );
        assertThat(invalidPct.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidPct.getBody()).containsEntry("error", "INVALID_PARAMETER_VALUE");

        // Actualizacion valida de PAR-08 -> invalida Redis, registra historia forward-only, audita y publica evento
        ResponseEntity<Map> updated = restTemplate.exchange(
                "/api/v1/iam/admin/parameters/PAR-08",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("value", 750), adminHeaders),
                Map.class
        );
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).containsEntry("value", 750);
        assertThat(updated.getBody()).containsEntry("version", 2);
        assertThat(redisTemplate.hasKey(GlobalParameterService.CACHE_KEY_PREFIX + "PAR-08")).isFalse();
        assertThat(redisTemplate.hasKey(GlobalParameterService.CACHE_KEY_ALL)).isFalse();

        // Lectura posterior devuelve 750 y vuelve a cachear
        ResponseEntity<Map> refetched = restTemplate.exchange(
                "/api/v1/iam/parameters/PAR-08",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(refetched.getBody()).containsEntry("value", 750);
        assertThat(redisTemplate.hasKey(GlobalParameterService.CACHE_KEY_PREFIX + "PAR-08")).isTrue();

        // Historial forward-only
        ResponseEntity<List> history = restTemplate.exchange(
                "/api/v1/iam/admin/parameters/PAR-08/history",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                List.class
        );
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(1);
        Map<?, ?> entry = (Map<?, ?>) history.getBody().getFirst();
        assertThat(entry.get("previousValue")).isEqualTo(500);
        assertThat(entry.get("newValue")).isEqualTo(750);
        assertThat(entry.get("effectiveFrom")).isNotNull();

        // Evento RabbitMQ config.parameter.updated con event_id UUID
        ArgumentCaptor<EventEnvelope> eventCaptor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(IamEventPublisher.ROUTING_CONFIG_PARAMETER_UPDATED),
                eventCaptor.capture()
        );
        EventEnvelope envelope = eventCaptor.getValue();
        assertThat(envelope.event_id()).isNotNull();
        assertThat(envelope.payload()).containsEntry("parameter_code", "PAR-08");
        assertThat(envelope.payload()).containsEntry("new_value", "750");

        // Consulta paginada de auditoria
        ResponseEntity<Map> auditPage = restTemplate.exchange(
                "/api/v1/iam/admin/audit-logs?action=CONFIG_PARAMETER_UPDATED&page=0&size=10",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(auditPage.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) auditPage.getBody().get("items")).isNotEmpty();
    }

    @Test
    void managesUserPreferencesWithSpanishDefault() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        HttpHeaders headers = internalHeaders(root.getId(), Role.ALUMNO);

        ResponseEntity<Map> initial = restTemplate.exchange(
                "/api/v1/iam/me/preferences",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                Map.class
        );
        assertThat(initial.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initial.getBody()).containsEntry("language", "es");
        assertThat(initial.getBody()).containsEntry("theme", "dark");

        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> updated = restTemplate.exchange(
                "/api/v1/iam/me/preferences",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("language", "es", "theme", "light"), headers),
                Map.class
        );
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).containsEntry("theme", "light");

        ResponseEntity<Map> invalidLang = restTemplate.exchange(
                "/api/v1/iam/me/preferences",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("language", "xx", "theme", "dark"), headers),
                Map.class
        );
        assertThat(invalidLang.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidLang.getBody()).containsEntry("error", "UNSUPPORTED_LANGUAGE");
    }

    private HttpHeaders internalHeaders(UUID userId, Role role) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return headers;
    }
}
