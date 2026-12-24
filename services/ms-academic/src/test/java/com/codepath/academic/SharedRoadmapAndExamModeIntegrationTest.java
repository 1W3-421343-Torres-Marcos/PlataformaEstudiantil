package com.codepath.academic;

import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SharedRoadmapAndExamModeIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void sharedRoadmapRequiresAdminModerationAndExamEnforcesServerWindow() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID profA = UUID.randomUUID();
        UUID profB = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        HttpHeaders adminH = headers(adminId, Role.ADMIN, "admin.f64@codepath.edu.ar", "ADM-64");
        HttpHeaders profAH = headers(profA, Role.PROFESOR, "profa.f64@codepath.edu.ar", "PA-64");
        HttpHeaders profBH = headers(profB, Role.PROFESOR, "profb.f64@codepath.edu.ar", "PB-64");
        HttpHeaders stuH = headers(studentId, Role.ALUMNO, "stu.f64@codepath.edu.ar", "9640");

        // Setup Course A (source) and Course B (target)
        ResponseEntity<Map> courseAResp = rest.postForEntity("/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso Origen F6.4"), profAH), Map.class);
        UUID courseA = UUID.fromString((String) courseAResp.getBody().get("id"));
        String inviteA = (String) courseAResp.getBody().get("inviteCode");

        ResponseEntity<Map> courseBResp = rest.postForEntity("/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso Destino F6.4"), profBH), Map.class);
        UUID courseB = UUID.fromString((String) courseBResp.getBody().get("id"));

        // 1. Propose shared roadmap -> PENDING_MODERATION
        ResponseEntity<String> proposeResp = rest.postForEntity("/api/v1/academic/shared-roadmaps",
                new HttpEntity<>(Map.of("sourceCourseId", courseA, "title", "Ruta Algoritmos Avanzada", "description", "Compartida"), profAH),
                String.class);
        assertThat(proposeResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID templateId = UUID.fromString(objectMapper.readTree(proposeResp.getBody()).path("id").asText());

        // 2. Import before ADMIN approval -> 403 SHARED_ROADMAP_NOT_APPROVED
        ResponseEntity<String> blockedImport = rest.postForEntity(
                "/api/v1/academic/shared-roadmaps/" + templateId + "/import",
                new HttpEntity<>(Map.of("targetCourseId", courseB), profBH), String.class);
        assertThat(blockedImport.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 3. ADMIN approves -> import succeeds
        ResponseEntity<String> modResp = rest.postForEntity(
                "/api/v1/academic/shared-roadmaps/" + templateId + "/moderate",
                new HttpEntity<>(Map.of("decision", "APPROVED", "note", "Aprobado por calidad"), adminH), String.class);
        assertThat(modResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(modResp.getBody()).path("status").asText()).isEqualTo("APPROVED");

        ResponseEntity<String> importOk = rest.postForEntity(
                "/api/v1/academic/shared-roadmaps/" + templateId + "/import",
                new HttpEntity<>(Map.of("targetCourseId", courseB), profBH), String.class);
        assertThat(importOk.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 4. Exam mode setup in active course A
        rest.postForEntity("/api/v1/academic/courses/" + courseA + "/roster",
                new HttpEntity<>(Map.of("legajo", "9640", "email", "stu.f64@codepath.edu.ar"), profAH), Map.class);
        AI_CALIBRATION_APPROVED.set(true);
        rest.postForEntity("/api/v1/academic/courses/" + courseA + "/activate", new HttpEntity<>(profAH), Map.class);
        rest.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteA), stuH), Map.class);

        ResponseEntity<Map> chResp = rest.postForEntity("/api/v1/academic/challenges",
                new HttpEntity<>(Map.of(
                        "title", "Pregunta Examen",
                        "statementMd", "1+1?",
                        "category", "THEORETICAL",
                        "subtype", "MULTIPLE_CHOICE",
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "maxRetries", 1,
                        "theoreticalConfig", Map.of("options", List.of("1", "2"), "correctIndex", 1),
                        "lifeRecoveryPool", false
                ), profAH), Map.class);
        UUID challengeId = UUID.fromString((String) chResp.getBody().get("id"));

        Instant now = Instant.now();
        // Future exam -> 403 EXAM_NOT_STARTED
        ResponseEntity<String> futureExamResp = rest.postForEntity("/api/v1/academic/courses/" + courseA + "/exams",
                new HttpEntity<>(Map.of("title", "Futuro", "startsAt", now.plus(1, ChronoUnit.HOURS).toString(),
                        "endsAt", now.plus(2, ChronoUnit.HOURS).toString(), "challengeIds", List.of(challengeId)), profAH), String.class);
        UUID futureExamId = UUID.fromString(objectMapper.readTree(futureExamResp.getBody()).path("id").asText());
        ResponseEntity<String> tooEarly = rest.postForEntity(
                "/api/v1/academic/courses/" + courseA + "/exams/" + futureExamId + "/challenges/" + challengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), stuH), String.class);
        assertThat(tooEarly.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Past exam -> 403 EXAM_WINDOW_CLOSED
        ResponseEntity<String> pastExamResp = rest.postForEntity("/api/v1/academic/courses/" + courseA + "/exams",
                new HttpEntity<>(Map.of("title", "Cerrado", "startsAt", now.minus(2, ChronoUnit.HOURS).toString(),
                        "endsAt", now.minus(1, ChronoUnit.HOURS).toString(), "challengeIds", List.of(challengeId)), profAH), String.class);
        UUID pastExamId = UUID.fromString(objectMapper.readTree(pastExamResp.getBody()).path("id").asText());
        ResponseEntity<String> tooLate = rest.postForEntity(
                "/api/v1/academic/courses/" + courseA + "/exams/" + pastExamId + "/challenges/" + challengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), stuH), String.class);
        assertThat(tooLate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Open exam -> 200 OK PASSED
        ResponseEntity<String> openExamResp = rest.postForEntity("/api/v1/academic/courses/" + courseA + "/exams",
                new HttpEntity<>(Map.of("title", "Parcial En Vivo", "startsAt", now.minus(10, ChronoUnit.MINUTES).toString(),
                        "endsAt", now.plus(50, ChronoUnit.MINUTES).toString(), "challengeIds", List.of(challengeId)), profAH), String.class);
        UUID openExamId = UUID.fromString(objectMapper.readTree(openExamResp.getBody()).path("id").asText());
        ResponseEntity<String> onTime = rest.exchange(
                "/api/v1/academic/courses/" + courseA + "/exams/" + openExamId + "/challenges/" + challengeId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), stuH), String.class);
        assertThat(onTime.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode result = objectMapper.readTree(onTime.getBody());
        assertThat(result.path("status").asText()).isEqualTo("PASSED");
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        h.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        h.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        h.set(GatewayAuthFilter.HEADER_CORRELATION_ID, "corr-f64-" + UUID.randomUUID());
        return h;
    }
}
