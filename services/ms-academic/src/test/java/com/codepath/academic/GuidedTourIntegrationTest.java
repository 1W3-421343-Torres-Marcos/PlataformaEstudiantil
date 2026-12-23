package com.codepath.academic;

import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.messaging.EventEnvelope;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class GuidedTourIntegrationTest extends AbstractAcademicIntegrationTest {

    @DynamicPropertySource
    static void enableGuidedTourEnforcement(DynamicPropertyRegistry registry) {
        registry.add("app.guided-tour.enforce", () -> "true");
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void enforcesMandatoryTourGitWorkflowDeferredRewardAndCourseAdditionalTours() {
        UUID profId = UUID.randomUUID();
        UUID studentWithCourseId = UUID.randomUUID();
        UUID studentNoCourseId = UUID.randomUUID();

        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof.f51@codepath.edu.ar", "PROF-51");
        HttpHeaders stuHeaders = headers(studentWithCourseId, Role.ALUMNO, "alu1.f51@codepath.edu.ar", "5101");
        HttpHeaders stuLateHeaders = headers(studentNoCourseId, Role.ALUMNO, "alu2.f51@codepath.edu.ar", "5102");

        // 1. Profesor sin tour bloqueado para crear curso
        ResponseEntity<Map> blockedCreate = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Bloqueado"), profHeaders),
                Map.class
        );
        assertThat(blockedCreate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blockedCreate.getBody().get("error")).isEqualTo("GUIDED_TOUR_REQUIRED");

        // 2. Profesor completa tour general + borrador desafio
        restTemplate.postForEntity("/api/v1/academic/tours/mandatory/general/complete", new HttpEntity<>(profHeaders), Map.class);
        ResponseEntity<Map> badDraft = restTemplate.postForEntity(
                "/api/v1/academic/tours/mandatory/role/validate-step",
                new HttpEntity<>(Map.of("stepKey", "CHALLENGE_DRAFT", "input", Map.of("title", "T", "difficulty", "BASICO", "mandatory", true, "maxRetries", 99)), profHeaders),
                Map.class
        );
        assertThat(badDraft.getBody().get("valid")).isEqualTo(false);
        ResponseEntity<Map> goodDraft = restTemplate.postForEntity(
                "/api/v1/academic/tours/mandatory/role/validate-step",
                new HttpEntity<>(Map.of("stepKey", "CHALLENGE_DRAFT", "input", Map.of("title", "Hola Mundo", "difficulty", "BASICO", "mandatory", true, "maxRetries", 2)), profHeaders),
                Map.class
        );
        assertThat(goodDraft.getBody().get("valid")).isEqualTo(true);
        ResponseEntity<Map> profDone = restTemplate.postForEntity("/api/v1/academic/tours/mandatory/role/complete", new HttpEntity<>(profHeaders), Map.class);
        assertThat(profDone.getBody().get("status")).isEqualTo("COMPLETED");

        // 3. Profesor crea curso, padron, desafio y activa
        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso F5.1"), profHeaders),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));
        String inviteCode = (String) created.getBody().get("inviteCode");

        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "5101", "email", "alu1.f51@codepath.edu.ar"), profHeaders), Map.class);
        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "5102", "email", "alu2.f51@codepath.edu.ar"), profHeaders), Map.class);
        AI_CALIBRATION_APPROVED.set(true);
        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/activate", new HttpEntity<>(profHeaders), Map.class);

        ResponseEntity<Map> chResp = restTemplate.postForEntity(
                "/api/v1/academic/challenges",
                new HttpEntity<>(Map.of(
                        "title", "Teorico F5.1",
                        "statementMd", "Pregunta",
                        "category", "THEORETICAL",
                        "subtype", "MULTIPLE_CHOICE",
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "maxRetries", 2,
                        "theoreticalConfig", Map.of("options", List.of("A", "B"), "correctIndex", 0)
                ), profHeaders),
                Map.class
        );
        UUID challengeId = UUID.fromString((String) chResp.getBody().get("id"));
        ResponseEntity<Map> roadmap = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap", HttpMethod.GET, new HttpEntity<>(profHeaders), Map.class);
        List<Map<String, Object>> sections = (List<Map<String, Object>>) roadmap.getBody().get("sections");
        String sectionId = (String) sections.get(0).get("id");
        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + sectionId + "/nodes",
                new HttpEntity<>(Map.of("challengeId", challengeId, "title", "Nodo 1", "orderIndex", 0, "mandatory", true), profHeaders),
                Map.class
        );

        // 4. Alumno 1 matriculado pero sin tour -> bloqueado en submit
        restTemplate.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), stuHeaders), Map.class);
        ResponseEntity<Map> blockedSubmit = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + challengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 0)), stuHeaders),
                Map.class
        );
        assertThat(blockedSubmit.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blockedSubmit.getBody().get("error")).isEqualTo("GUIDED_TOUR_REQUIRED");

        // 5. Alumno 1 completa general + 4 pasos Git -> recompensa real y AWAITING_REDEMPTION_TOUR
        completeGitSteps(stuHeaders);
        ResponseEntity<Map> stuRoleDone = restTemplate.postForEntity("/api/v1/academic/tours/mandatory/role/complete", new HttpEntity<>(stuHeaders), Map.class);
        assertThat(stuRoleDone.getBody().get("status")).isEqualTo("AWAITING_REDEMPTION_TOUR");
        assertThat(stuRoleDone.getBody().get("rewardCourseId")).isEqualTo(courseId.toString());

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_GUIDED_TOUR_COMPLETED),
                captor.capture()
        );
        assertThat(captor.getAllValues().stream().anyMatch(e ->
                courseId.toString().equals(e.payload().get("course_id"))
                        && studentWithCourseId.toString().equals(e.payload().get("user_id"))
        )).isTrue();

        // 6. Completa tour de canje -> ya puede entregar
        ResponseEntity<Map> redemptionDone = restTemplate.postForEntity("/api/v1/academic/tours/mandatory/redemption/complete", new HttpEntity<>(stuHeaders), Map.class);
        assertThat(redemptionDone.getBody().get("status")).isEqualTo("COMPLETED");
        ResponseEntity<Map> allowedSubmit = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/challenges/" + challengeId + "/submit",
                new HttpEntity<>(Map.of("theoreticalAnswer", Map.of("selectedIndex", 0)), stuHeaders),
                Map.class
        );
        assertThat(allowedSubmit.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 7. Alumno 2 sin curso -> ROLE_DONE_AWAITING_REWARD_COURSE -> al unirse dispara recompensa diferida
        completeGitSteps(stuLateHeaders);
        ResponseEntity<Map> lateRoleDone = restTemplate.postForEntity("/api/v1/academic/tours/mandatory/role/complete", new HttpEntity<>(stuLateHeaders), Map.class);
        assertThat(lateRoleDone.getBody().get("status")).isEqualTo("ROLE_DONE_AWAITING_REWARD_COURSE");
        restTemplate.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), stuLateHeaders), Map.class);
        ResponseEntity<Map> lateStatus = restTemplate.exchange(
                "/api/v1/academic/tours/mandatory/status", HttpMethod.GET, new HttpEntity<>(stuLateHeaders), Map.class);
        assertThat(lateStatus.getBody().get("status")).isEqualTo("AWAITING_REDEMPTION_TOUR");
        assertThat(lateStatus.getBody().get("rewardCourseId")).isEqualTo(courseId.toString());

        // 8. Tours adicionales del curso (TEXT/VIDEO/PRESENTATION) con baja logica
        ResponseEntity<Map> unsafeUrl = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/tours",
                new HttpEntity<>(Map.of("title", "Malo", "format", "VIDEO", "mediaUrl", "javascript:alert(1)"), profHeaders),
                Map.class
        );
        assertThat(unsafeUrl.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<Map> tourCreated = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/tours",
                new HttpEntity<>(Map.of("title", "Guia Lab", "description", "Intro", "format", "TEXT", "contentBody", "Pasos del laboratorio"), profHeaders),
                Map.class
        );
        assertThat(tourCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String tourId = (String) tourCreated.getBody().get("id");
        ResponseEntity<Map> tourDone = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/tours/" + tourId + "/complete",
                new HttpEntity<>(stuHeaders),
                Map.class
        );
        assertThat(tourDone.getBody().get("completed")).isEqualTo(true);

        ResponseEntity<Void> deleted = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/tours/" + tourId,
                HttpMethod.DELETE,
                new HttpEntity<>(profHeaders),
                Void.class
        );
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<List> afterDelete = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/tours",
                HttpMethod.GET,
                new HttpEntity<>(stuHeaders),
                List.class
        );
        assertThat(afterDelete.getBody()).isEmpty();
    }

    private void completeGitSteps(HttpHeaders headers) {
        restTemplate.postForEntity("/api/v1/academic/tours/mandatory/general/complete", new HttpEntity<>(headers), Map.class);
        List<Map<String, Object>> steps = List.of(
                Map.of("stepKey", "GIT_STATUS", "input", Map.of("command", "git status")),
                Map.of("stepKey", "GIT_BRANCH", "input", Map.of("command", "git checkout -b feat/tour")),
                Map.of("stepKey", "GIT_COMMIT", "input", Map.of("command", "git add . && git commit -m 'init'")),
                Map.of("stepKey", "GIT_PUSH", "input", Map.of("command", "git push origin feat/tour"))
        );
        for (Map<String, Object> step : steps) {
            ResponseEntity<Map> resp = restTemplate.postForEntity(
                    "/api/v1/academic/tours/mandatory/role/validate-step",
                    new HttpEntity<>(step, headers),
                    Map.class
            );
            assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(resp.getBody().get("valid")).isEqualTo(true);
        }
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders h = new HttpHeaders();
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        h.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        h.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        h.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return h;
    }
}
