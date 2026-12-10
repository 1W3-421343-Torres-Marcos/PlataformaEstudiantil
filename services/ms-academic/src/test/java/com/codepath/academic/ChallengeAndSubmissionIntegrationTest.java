package com.codepath.academic;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.messaging.EventEnvelope;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class ChallengeAndSubmissionIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    CourseRepository courseRepository;

    @Test
    void validatesRetriesAgainstPar13EvaluatesTheoreticalAndPracticalViaJudge0AndEnforcesLocks() {
        UUID profId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof.f16@codepath.edu.ar", "PROF-16");
        HttpHeaders studentHeaders = headers(studentId, Role.ALUMNO, "alu.f16@codepath.edu.ar", "6001");

        // 1. Crear curso desde template, cargar padron, activar y matricular alumno
        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso Desafios F1.6"), profHeaders),
                Map.class
        );
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));
        String inviteCode = (String) created.getBody().get("inviteCode");

        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "6001", "email", "alu.f16@codepath.edu.ar"), profHeaders),
                Map.class
        );

        AI_CALIBRATION_APPROVED.set(true);
        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/activate", new HttpEntity<>(profHeaders), Map.class);
        restTemplate.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), studentHeaders), Map.class);

        // 2. Validar maxRetries > PAR-13 (3) rechazado (400)
        ResponseEntity<Map> invalidRetries = restTemplate.postForEntity(
                "/api/v1/academic/challenges",
                new HttpEntity<>(Map.of(
                        "title", "Invalido",
                        "statementMd", "Test",
                        "category", "THEORETICAL",
                        "subtype", "MULTIPLE_CHOICE",
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "maxRetries", 5
                ), profHeaders),
                Map.class
        );
        assertThat(invalidRetries.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidRetries.getBody()).containsEntry("error", "MAX_RETRIES_EXCEEDS_PAR13");

        // 3. Crear desafio teorico (maxRetries = 1) y desafio practico (maxRetries = 0, 2 test cases)
        ResponseEntity<Map> theoResp = restTemplate.postForEntity(
                "/api/v1/academic/challenges",
                new HttpEntity<>(Map.of(
                        "title", "Complejidad Binary Search",
                        "statementMd", "Cual es el orden temporal?",
                        "category", "THEORETICAL",
                        "subtype", "MULTIPLE_CHOICE",
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "maxRetries", 1,
                        "theoreticalConfig", Map.of("options", List.of("O(n)", "O(log n)"), "correctIndex", 1)
                ), profHeaders),
                Map.class
        );
        assertThat(theoResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID theoId = UUID.fromString((String) theoResp.getBody().get("id"));

        ResponseEntity<Map> pracResp = restTemplate.postForEntity(
                "/api/v1/academic/challenges",
                new HttpEntity<>(Map.of(
                        "title", "Imprimir 42",
                        "statementMd", "Imprime 42 en stdout",
                        "category", "PRACTICAL",
                        "subtype", "ALGORITHMS",
                        "difficulty", "MEDIO",
                        "mandatory", true,
                        "maxRetries", 0,
                        "languageId", 71,
                        "starterCode", "print(0)",
                        "testCases", List.of(
                                Map.of("stdin", "", "expectedOutput", "42"),
                                Map.of("stdin", "ignored", "expectedOutput", "42")
                        )
                ), profHeaders),
                Map.class
        );
        assertThat(pracResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID pracId = UUID.fromString((String) pracResp.getBody().get("id"));

        // Colocar theo en seccion 0 y prac en seccion 1 (500 XP -> bloqueada para estudiante con 0 XP)
        ResponseEntity<Map> roadmap = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        List<Map<String, Object>> sections = (List<Map<String, Object>>) roadmap.getBody().get("sections");
        UUID sec0Id = UUID.fromString((String) sections.get(0).get("id"));
        UUID sec1Id = UUID.fromString((String) sections.get(1).get("id"));

        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + sec0Id + "/nodes",
                new HttpEntity<>(Map.of("challengeId", theoId, "title", "Quiz Complejidad", "orderIndex", 0, "mandatory", true), profHeaders),
                Map.class
        );
        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + sec1Id + "/nodes",
                new HttpEntity<>(Map.of("challengeId", pracId, "title", "Lab 42", "orderIndex", 0, "mandatory", true), profHeaders),
                Map.class
        );

        // 4. Entrega teorica: intento 1 falla sin perder vida (attempt 1 <= maxRetries 1)
        ResponseEntity<Map> theoFail1 = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + theoId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 0)), studentHeaders),
                Map.class
        );
        assertThat(theoFail1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(theoFail1.getBody()).containsEntry("status", "FAILED").containsEntry("lifeLost", false);

        // Intento 2 falla y descuenta vida (attempt 2 > maxRetries 1)
        ResponseEntity<Map> theoFail2 = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + theoId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 0)), studentHeaders),
                Map.class
        );
        assertThat(theoFail2.getBody()).containsEntry("status", "FAILED").containsEntry("lifeLost", true);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_CHALLENGE_FAILED),
                any(EventEnvelope.class)
        );

        // Intento 3 aprueba -> challenge.submitted + challenge.completed
        ResponseEntity<Map> theoPass = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + theoId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), studentHeaders),
                Map.class
        );
        assertThat(theoPass.getBody()).containsEntry("status", "PASSED");

        // 5. Desafio practico en seccion 1 bloqueada -> 403 SECTION_LOCKED
        ResponseEntity<Map> lockedSubmit = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + pracId + "/submit",
                new HttpEntity<>(Map.of("sourceCode", "print(42)"), studentHeaders),
                Map.class
        );
        assertThat(lockedSubmit.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(lockedSubmit.getBody()).containsEntry("error", "SECTION_LOCKED");

        // Desbloquear seccion 1 bajando su umbral a 0 para probar flujo Judge0 en 3 fases
        restTemplate.put(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + sec1Id,
                new HttpEntity<>(Map.of("title", "Estructuras Lineales", "description", "Abierta", "unlockXpThreshold", 0), profHeaders)
        );

        // Entrega practica fallida con maxRetries=0 -> FAILED + lifeLost=true
        ResponseEntity<Map> pracFail = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + pracId + "/submit",
                new HttpEntity<>(Map.of("sourceCode", "print(0)"), studentHeaders),
                Map.class
        );
        assertThat(pracFail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pracFail.getBody()).containsEntry("status", "FAILED").containsEntry("lifeLost", true);

        // Entrega practica exitosa contra Judge0 -> PASSED 2/2 tests + challenge.submitted/completed
        ResponseEntity<Map> pracPass = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + pracId + "/submit",
                new HttpEntity<>(Map.of("sourceCode", "print(42)"), studentHeaders),
                Map.class
        );
        assertThat(pracPass.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pracPass.getBody())
                .containsEntry("status", "PASSED")
                .containsEntry("passedTests", 2)
                .containsEntry("totalTests", 2);

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_CHALLENGE_SUBMITTED),
                any(EventEnvelope.class)
        );
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_CHALLENGE_COMPLETED),
                any(EventEnvelope.class)
        );

        // Historial del alumno
        ResponseEntity<List> history = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + pracId + "/submissions/mine",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                List.class
        );
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(2);

        // Curso ARCHIVED rechaza entregas (409)
        CourseEntity toArchive = courseRepository.findById(courseId).orElseThrow();
        toArchive.archive(Instant.now());
        courseRepository.save(toArchive);

        ResponseEntity<Map> archivedSubmit = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + pracId + "/submit",
                new HttpEntity<>(Map.of("sourceCode", "print(42)"), studentHeaders),
                Map.class
        );
        assertThat(archivedSubmit.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(archivedSubmit.getBody()).containsEntry("error", "COURSE_ARCHIVED_READ_ONLY");
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        headers.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        headers.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return headers;
    }
}
