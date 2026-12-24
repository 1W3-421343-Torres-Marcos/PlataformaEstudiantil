package com.codepath.iam;

import com.codepath.iam.messaging.EventEnvelope;
import com.codepath.iam.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class RetentionPolicyIntegrationTest extends AbstractIamIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void retentionWarnsPreservesOnSilenceExtendsAndAnonymizesWithTombstone() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        HttpHeaders adminH = headers(adminId, "ADMIN");
        HttpHeaders studentH = headers(UUID.randomUUID(), "ALUMNO");

        // 1. Register course archived 5 years ago so it falls inside PAR-17 warning window
        Instant oldArchived = Instant.now().minus(5 * 365L, ChronoUnit.DAYS);
        ResponseEntity<String> regResp = rest.postForEntity(
                "/api/v1/iam/admin/retention/" + courseId + "/register-archived",
                new HttpEntity<>(Map.of("archivedAt", oldArchived.toString()), adminH),
                String.class
        );
        assertThat(regResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(regResp.getBody()).path("status").asText()).isEqualTo("ACTIVE_RETENTION");

        // 2. Evaluate due warnings -> PENDING_DECISION + retention.warning.due emitted
        ResponseEntity<String> evalResp = rest.postForEntity(
                "/api/v1/iam/admin/retention/evaluate",
                new HttpEntity<>(adminH),
                String.class
        );
        assertThat(evalResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode evalJson = objectMapper.readTree(evalResp.getBody());
        assertThat(evalJson.path("notifiedCount").asInt()).isGreaterThanOrEqualTo(1);

        // Non-admin forbidden
        ResponseEntity<String> denied = rest.postForEntity(
                "/api/v1/iam/admin/retention/evaluate",
                new HttpEntity<>(studentH),
                String.class
        );
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 3. Admin EXTEND preserves data
        ResponseEntity<String> extResp = rest.postForEntity(
                "/api/v1/iam/admin/retention/" + courseId + "/decide",
                new HttpEntity<>(Map.of("decision", "EXTEND", "extendYears", 2, "note", "Auditoria pendiente"), adminH),
                String.class
        );
        assertThat(extResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(extResp.getBody()).path("status").asText()).isEqualTo("EXTENDED");

        // 4. Admin ANONYMIZE creates tombstone & emits retention.anonymization.executed
        ResponseEntity<String> anonResp = rest.postForEntity(
                "/api/v1/iam/admin/retention/" + courseId + "/decide",
                new HttpEntity<>(Map.of("decision", "ANONYMIZE", "note", "Cumplimiento PAR-16"), adminH),
                String.class
        );
        assertThat(anonResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(anonResp.getBody()).path("status").asText()).isEqualTo("ANONYMIZED");

        // 5. Attempting to re-register after tombstone returns 409 RETENTION_TOMBSTONE_ACTIVE
        ResponseEntity<String> resurrectResp = rest.postForEntity(
                "/api/v1/iam/admin/retention/" + courseId + "/register-archived",
                new HttpEntity<>(Map.of("archivedAt", Instant.now().toString()), adminH),
                String.class
        );
        assertThat(resurrectResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(rabbitTemplate, atLeastOnce())
                .convertAndSend(eq("codepath.events"), eq("retention.anonymization.executed"), captor.capture());
        assertThat(captor.getAllValues())
                .anySatisfy(e -> assertThat(e.payload().get("course_id")).isEqualTo(courseId.toString()));
    }

    private HttpHeaders headers(UUID userId, String role) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role);
        h.set(GatewayAuthFilter.HEADER_CORRELATION_ID, "corr-ret-" + UUID.randomUUID());
        return h;
    }
}
