package com.codepath.academic;

import com.codepath.academic.messaging.EventEnvelope;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class LlmChallengeIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void studentGeneratesAndSubmitsLlmChallengeWithoutLifeLossAndEmitsFlag() throws Exception {
        UUID profId = UUID.randomUUID();
        UUID studentA = UUID.randomUUID();
        UUID studentB = UUID.randomUUID();

        HttpHeaders profH = headers(profId, Role.PROFESOR, "prof.llm@codepath.edu.ar", "PROF-LLM");
        HttpHeaders hA = headers(studentA, Role.ALUMNO, "a.llm@codepath.edu.ar", "9001");
        HttpHeaders hB = headers(studentB, Role.ALUMNO, "b.llm@codepath.edu.ar", "9002");

        // 1. Create course, roster, activate, enroll both students
        ResponseEntity<Map> created = rest.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso LLM F6.3"), profH),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));
        String inviteCode = (String) created.getBody().get("inviteCode");

        rest.postForEntity("/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "9001", "email", "a.llm@codepath.edu.ar"), profH), Map.class);
        rest.postForEntity("/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "9002", "email", "b.llm@codepath.edu.ar"), profH), Map.class);

        AI_CALIBRATION_APPROVED.set(true);
        rest.postForEntity("/api/v1/academic/courses/" + courseId + "/activate", new HttpEntity<>(profH), Map.class);
        rest.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), hA), Map.class);
        rest.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), hB), Map.class);

        // 2. Student A generates LLM challenge
        ResponseEntity<String> genResp = rest.exchange(
                "/api/v1/academic/courses/" + courseId + "/llm-challenges/generate",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("topic", "Pilas", "difficulty", "BASICO", "language", "python"), hA),
                String.class
        );
        assertThat(genResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode genJson = objectMapper.readTree(genResp.getBody());
        UUID challengeId = UUID.fromString(genJson.path("id").asText());
        assertThat(genJson.path("isLlmGenerated").asBoolean()).isTrue();

        // 3. List mine returns only Student A's challenge
        ResponseEntity<String> mineA = rest.exchange(
                "/api/v1/academic/courses/" + courseId + "/llm-challenges/mine",
                HttpMethod.GET, new HttpEntity<>(hA), String.class
        );
        assertThat(objectMapper.readTree(mineA.getBody()).path("items").size()).isEqualTo(1);

        ResponseEntity<String> mineB = rest.exchange(
                "/api/v1/academic/courses/" + courseId + "/llm-challenges/mine",
                HttpMethod.GET, new HttpEntity<>(hB), String.class
        );
        assertThat(objectMapper.readTree(mineB.getBody()).path("items").size()).isEqualTo(0);

        // 4. Student B cannot submit Student A's personal LLM challenge (403)
        ResponseEntity<String> forbiddenResp = rest.exchange(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + challengeId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("sourceCode", "print(42)", "languageId", 71), hB),
                String.class
        );
        assertThat(forbiddenResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 5. Failing submission never consumes lives
        ResponseEntity<String> failResp = rest.exchange(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + challengeId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("sourceCode", "print(0)", "languageId", 71), hA),
                String.class
        );
        assertThat(failResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode failJson = objectMapper.readTree(failResp.getBody());
        assertThat(failJson.path("status").asText()).isEqualTo("FAILED");
        assertThat(failJson.path("lifeLost").asBoolean()).isFalse();

        // 6. Passing submission emits challenge.completed with is_llm_generated = true
        ResponseEntity<String> passResp = rest.exchange(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + challengeId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("sourceCode", "print(42)", "languageId", 71), hA),
                String.class
        );
        assertThat(passResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(passResp.getBody()).path("status").asText()).isEqualTo("PASSED");

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(rabbitTemplate, atLeastOnce())
                .convertAndSend(eq("codepath.events"), eq("challenge.completed"), captor.capture());
        assertThat(captor.getAllValues())
                .anySatisfy(env -> {
                    assertThat(env.payload().get("challenge_id")).isEqualTo(challengeId.toString());
                    assertThat(env.payload().get("is_llm_generated")).isEqualTo(true);
                });
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        h.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        h.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        h.set(GatewayAuthFilter.HEADER_CORRELATION_ID, "corr-llm-" + UUID.randomUUID());
        return h;
    }
}
