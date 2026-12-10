package com.codepath.academic;

import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.messaging.EventEnvelope;
import com.codepath.academic.messaging.WalletLivesUpdatedHandler;
import com.codepath.academic.messaging.WalletXpUpdatedHandler;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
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

class LifeRecoveryPoolIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletXpUpdatedHandler walletXpUpdatedHandler;

    @Autowired
    private WalletLivesUpdatedHandler walletLivesUpdatedHandler;

    @Test
    void enforcesZeroLivesLockHandlesEmptyPoolPrioritizesUnsolvedAndUnlocksAfterRecovery() {
        UUID profId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof.f22@codepath.edu.ar", "PROF-22");
        HttpHeaders studentHeaders = headers(studentId, Role.ALUMNO, "alu.f22@codepath.edu.ar", "7001");

        // 1. Curso desde template, padron, activacion e inscripcion
        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso Vidas F2.2"), profHeaders),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));
        String inviteCode = (String) created.getBody().get("inviteCode");

        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "7001", "email", "alu.f22@codepath.edu.ar"), profHeaders),
                Map.class
        );
        AI_CALIBRATION_APPROVED.set(true);
        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/activate", new HttpEntity<>(profHeaders), Map.class);
        restTemplate.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), studentHeaders), Map.class);

        // 2. Crear desafio teorico normal (inicialmente fuera del pool)
        ResponseEntity<Map> normalResp = restTemplate.postForEntity(
                "/api/v1/academic/challenges",
                new HttpEntity<>(Map.of(
                        "title", "Desafio Teorico Previo",
                        "statementMd", "2+2?",
                        "category", "THEORETICAL",
                        "subtype", "MULTIPLE_CHOICE",
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "maxRetries", 1,
                        "theoreticalConfig", Map.of("options", List.of("3", "4"), "correctIndex", 1),
                        "lifeRecoveryPool", false
                ), profHeaders),
                Map.class
        );
        UUID normalChallengeId = UUID.fromString((String) normalResp.getBody().get("id"));

        // Antes de vincularlo al roadmap, ALUMNO recibe 403 CHALLENGE_NOT_IN_COURSE_ROADMAP
        ResponseEntity<Map> notInRoadmap = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + normalChallengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), studentHeaders),
                Map.class
        );
        assertThat(notInRoadmap.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(notInRoadmap.getBody()).containsEntry("error", "CHALLENGE_NOT_IN_COURSE_ROADMAP");

        // Vincular normalChallengeId a la seccion 0 del roadmap
        ResponseEntity<Map> roadmap = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        List<Map<String, Object>> sections = (List<Map<String, Object>>) roadmap.getBody().get("sections");
        UUID sec0Id = UUID.fromString((String) sections.get(0).get("id"));
        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + sec0Id + "/nodes",
                new HttpEntity<>(Map.of("challengeId", normalChallengeId, "title", "Quiz 1", "orderIndex", 0, "mandatory", true), profHeaders),
                Map.class
        );

        // Vincular el mismo desafio otra vez en el curso -> 409 CHALLENGE_ALREADY_IN_ROADMAP
        ResponseEntity<Map> duplicateNode = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + sec0Id + "/nodes",
                new HttpEntity<>(Map.of("challengeId", normalChallengeId, "title", "Quiz 1 Duplicado", "orderIndex", 1, "mandatory", true), profHeaders),
                Map.class
        );
        assertThat(duplicateNode.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateNode.getBody()).containsEntry("error", "CHALLENGE_ALREADY_IN_ROADMAP");

        // Simular wallet.xp.updated previo (wallet_version=1) -> current_lives=3 por defecto V5 => NO bloquea entregas
        assertThat(walletXpUpdatedHandler.handleEvent(envelope("wallet.xp.updated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "total_xp", 100,
                "wallet_version", 1
        )))).isTrue();

        ResponseEntity<Map> initialPass = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + normalChallengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), studentHeaders),
                Map.class
        );
        assertThat(initialPass.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initialPass.getBody()).containsEntry("status", "PASSED");

        // 3. wallet.lives.updated con 0 vidas (wallet_version=2) -> bloquea entregas normales con 409 STUDENT_ZERO_LIVES_LOCKED
        assertThat(walletLivesUpdatedHandler.handleEvent(envelope("wallet.lives.updated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "current_lives", 0,
                "max_lives", 3,
                "historical_lives_lost", 3,
                "recovery_required", true,
                "wallet_version", 2
        )))).isTrue();

        ResponseEntity<Map> lockedSubmit = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + normalChallengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), studentHeaders),
                Map.class
        );
        assertThat(lockedSubmit.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(lockedSubmit.getBody()).containsEntry("error", "STUDENT_ZERO_LIVES_LOCKED");

        // 4. Pool vacio -> 409 RECOVERY_POOL_EMPTY
        ResponseEntity<Map> emptyPoolNext = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/life-recovery/next",
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(emptyPoolNext.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(emptyPoolNext.getBody()).containsEntry("error", "RECOVERY_POOL_EMPTY");

        // 5. Agregar desafio ya aprobado (normalChallengeId) + desafio NO aprobado (poolUnsolved) al pool
        ResponseEntity<Map> updatedPoolA = restTemplate.exchange(
                "/api/v1/academic/challenges/" + normalChallengeId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "title", "Desafio Teorico Previo",
                        "statementMd", "2+2?",
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "maxRetries", 1,
                        "theoreticalConfig", Map.of("options", List.of("3", "4"), "correctIndex", 1),
                        "lifeRecoveryPool", true
                ), profHeaders),
                Map.class
        );
        assertThat(updatedPoolA.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> poolUnsolvedResp = restTemplate.postForEntity(
                "/api/v1/academic/challenges",
                new HttpEntity<>(Map.ofEntries(
                        Map.entry("title", "Recuperacion Python 42"),
                        Map.entry("statementMd", "Imprime 42"),
                        Map.entry("category", "PRACTICAL"),
                        Map.entry("subtype", "ALGORITHMS"),
                        Map.entry("difficulty", "BASICO"),
                        Map.entry("mandatory", false),
                        Map.entry("maxRetries", 0),
                        Map.entry("languageId", 71),
                        Map.entry("starterCode", "print(0)"),
                        Map.entry("testCases", List.of(Map.of("stdin", "", "expectedOutput", "42"))),
                        Map.entry("lifeRecoveryPool", true)
                ), profHeaders),
                Map.class
        );
        assertThat(poolUnsolvedResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID poolUnsolvedId = UUID.fromString((String) poolUnsolvedResp.getBody().get("id"));

        // Debe priorizar el desafio no aprobado (poolUnsolvedId) y mantenerlo asignado en llamadas sucesivas
        ResponseEntity<Map> next1 = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/life-recovery/next",
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(next1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(next1.getBody()).containsEntry("id", poolUnsolvedId.toString());

        ResponseEntity<Map> next2 = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/life-recovery/next",
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(next2.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(next2.getBody()).containsEntry("id", poolUnsolvedId.toString());

        // 6. Multiples fallos en recuperacion: reintentos ilimitados y lifeLost = false siempre
        for (int i = 0; i < 2; i++) {
            ResponseEntity<Map> failedRecovery = restTemplate.postForEntity(
                    "/api/v1/academic/courses/" + courseId + "/life-recovery/submit",
                    new HttpEntity<>(Map.of("sourceCode", "print(0)", "languageId", 71), studentHeaders),
                    Map.class
            );
            assertThat(failedRecovery.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(failedRecovery.getBody())
                    .containsEntry("status", "FAILED")
                    .containsEntry("lifeLost", false);
        }

        // 7. Aprobacion en recuperacion -> emite life_recovery.completed
        ResponseEntity<Map> passedRecovery = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/life-recovery/submit",
                new HttpEntity<>(Map.of("sourceCode", "print(42)", "languageId", 71), studentHeaders),
                Map.class
        );
        assertThat(passedRecovery.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(passedRecovery.getBody())
                .containsEntry("status", "PASSED")
                .containsEntry("lifeLost", false);

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_LIFE_RECOVERY_COMPLETED),
                any(EventEnvelope.class)
        );

        // Evento desordenado (wallet_version=1 < 2) debe ser ignorado
        assertThat(walletLivesUpdatedHandler.handleEvent(envelope("wallet.lives.updated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "current_lives", 0,
                "max_lives", 3,
                "historical_lives_lost", 3,
                "recovery_required", true,
                "wallet_version", 1
        )))).isFalse();

        // 8. wallet.lives.updated (current_lives=1, recovery_required=false, wallet_version=3) desbloquea entregas normales
        assertThat(walletLivesUpdatedHandler.handleEvent(envelope("wallet.lives.updated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "current_lives", 1,
                "max_lives", 3,
                "historical_lives_lost", 3,
                "recovery_required", false,
                "wallet_version", 3
        )))).isTrue();

        ResponseEntity<Map> unlockedSubmit = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + normalChallengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 1)), studentHeaders),
                Map.class
        );
        assertThat(unlockedSubmit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(unlockedSubmit.getBody()).containsEntry("status", "PASSED");

        // 9. Modo practica: tras haber aprobado normalChallengeId, un fallo posterior superando maxRetries NO descuenta vida
        for (int i = 0; i < 2; i++) {
            ResponseEntity<Map> practiceFail = restTemplate.postForEntity(
                    "/api/v1/academic/courses/" + courseId + "/challenges/" + normalChallengeId + "/submit",
                    new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 0)), studentHeaders),
                    Map.class
            );
            assertThat(practiceFail.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(practiceFail.getBody())
                    .containsEntry("status", "FAILED")
                    .containsEntry("lifeLost", false);
        }
    }

    private EventEnvelope envelope(String type, Map<String, Object> payload) {
        return new EventEnvelope(
                UUID.randomUUID(),
                type,
                "1.0",
                Instant.now(),
                UUID.randomUUID().toString(),
                "test",
                payload
        );
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders h = new HttpHeaders();
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        h.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        h.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        return h;
    }
}
