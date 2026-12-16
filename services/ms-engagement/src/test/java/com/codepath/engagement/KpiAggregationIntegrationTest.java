package com.codepath.engagement;

import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.repository.SurveyPeriodRepository;
import com.codepath.engagement.domain.service.EngagementProjectionService;
import com.codepath.engagement.infrastructure.cache.ParameterCacheReader;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository;
import com.codepath.engagement.messaging.EventEnvelope;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class KpiAggregationIntegrationTest extends AbstractEngagementIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EngagementProjectionService projectionService;

    @Autowired
    private SurveyPeriodRepository surveyPeriodRepository;

    @Autowired
    private SurveysAnonRepository surveysAnonRepository;

    @Autowired
    private ParameterCacheReader parameterCacheReader;

    @Test
    @SuppressWarnings("unchecked")
    void enforcesKpi01To07AbstentionDenominatorAndPar18HidingRules() throws Exception {
        // Garantizar PAR-18 = 5 al iniciar
        projectionService.handleEvent(envelope("config.parameter.updated", Map.of(
                "parameter_code", "PAR-18",
                "new_value", "5",
                "updated_by", UUID.randomUUID().toString(),
                "effective_from", Instant.now().toString()
        )));

        UUID profId = UUID.randomUUID();
        UUID otherProfId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();

        projectionService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Ingenieria KPI F4.2",
                "status", "ACTIVE"
        )));

        List<UUID> students = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            UUID sid = UUID.randomUUID();
            students.add(sid);
            projectionService.handleEvent(envelope("course.enrollment.validated", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", sid.toString(),
                    "legajo", "500" + i,
                    "email", "alu" + i + "@codepath.edu.ar"
            )));
        }

        // Proyecciones academicas y de IA para KPI-04..07
        projectionService.handleEvent(envelope("course.roadmap.mandatory_updated", Map.of(
                "course_id", courseId.toString(),
                "mandatory_challenge_ids", List.of(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        )));
        for (int i = 0; i < 10; i++) {
            projectionService.handleEvent(envelope("challenge.submitted", Map.of(
                    "submission_id", UUID.randomUUID().toString(),
                    "course_id", courseId.toString(),
                    "user_id", students.get(i % 8).toString(),
                    "challenge_id", UUID.randomUUID().toString(),
                    "category", "PRACTICAL",
                    "attempt_number", 1
            )));
        }
        for (int i = 0; i < 8; i++) {
            projectionService.handleEvent(envelope("challenge.completed", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", students.get(i).toString(),
                    "challenge_id", UUID.randomUUID().toString(),
                    "difficulty", "BASICO",
                    "mandatory", true,
                    "is_llm_generated", false
            )));
        }
        projectionService.handleEvent(envelope("challenge.failed", Map.of(
                "course_id", courseId.toString(),
                "user_id", students.get(0).toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "attempt_number", 2,
                "max_retries", 1,
                "life_lost", true
        )));
        projectionService.handleEvent(envelope("wallet.lives.updated", Map.of(
                "course_id", courseId.toString(),
                "user_id", students.get(0).toString(),
                "current_lives", 0,
                "max_lives", 3,
                "historical_lives_lost", 3,
                "recovery_required", true,
                "wallet_version", 3L
        )));
        projectionService.handleEvent(envelope("life_recovery.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", students.get(0).toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "attempt_number", 1
        )));
        UUID eval1 = UUID.randomUUID();
        UUID eval2 = UUID.randomUUID();
        projectionService.handleEvent(envelope("ai.evaluation.completed", Map.of(
                "submission_id", UUID.randomUUID().toString(),
                "course_id", courseId.toString(),
                "user_id", students.get(0).toString(),
                "modifier_pct", 10.0,
                "model_id", "mock",
                "model_version", "1",
                "rubric_version", "v1"
        )));
        projectionService.handleEvent(envelope("ai.evaluation.completed", Map.of(
                "submission_id", UUID.randomUUID().toString(),
                "course_id", courseId.toString(),
                "user_id", students.get(1).toString(),
                "modifier_pct", 20.0,
                "model_id", "mock",
                "model_version", "1",
                "rubric_version", "v1"
        )));
        projectionService.handleEvent(envelope("ai.appeal.overridden", Map.of(
                "appeal_id", UUID.randomUUID().toString(),
                "evaluation_id", eval2.toString(),
                "submission_id", eval1.toString(),
                "course_id", courseId.toString(),
                "user_id", students.get(1).toString(),
                "old_modifier_pct", 20.0,
                "new_modifier_pct", 5.0,
                "resolved_by", profId.toString(),
                "resolution_note", "Ajuste tras revision"
        )));
        projectionService.handleEvent(envelope("ai.jailbreak.detected", Map.of(
                "incident_id", UUID.randomUUID().toString(),
                "course_id", courseId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "student_user_id", students.get(2).toString(),
                "session_id", "sess-1",
                "incident_type", "JAILBREAK",
                "severity", "HIGH",
                "detected_at", Instant.now().toString()
        )));

        // 1. Control de acceso: ALUMNO y otro PROFESOR rechazados (403); PROFESOR en /admin/kpis rechazado (403)
        assertThat(restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(students.get(0), "ALUMNO")),
                Map.class
        ).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(otherProfId, "PROFESOR")),
                Map.class
        ).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(restTemplate.exchange(
                "/api/v1/engagement/admin/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        ).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 2. Curso abierto -> KPI-01 oculto (COURSE_NOT_CLOSED)
        ResponseEntity<Map> openKpis = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(openKpis.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> kpi01Open = (Map<String, Object>) openKpis.getBody().get("kpi01CourseCsat");
        assertThat(kpi01Open).containsEntry("csatVisible", false).containsEntry("hiddenReason", "COURSE_NOT_CLOSED");

        // 3. Cerrar curso -> 4 respondidas + 3 abstenciones (4 < PAR-18=5 -> sigue oculto)
        projectionService.handleEvent(envelope("course.grades.confirmed", Map.of(
                "course_id", courseId.toString(),
                "confirmed_by", profId.toString(),
                "total_students", 8,
                "status_counts", Map.of("PROMOCIONADO", 4, "REGULAR", 2, "NO_REGULAR", 1, "ABANDONO", 1),
                "confirmed_at", Instant.now().toString()
        )));

        UUID periodId = surveyPeriodRepository
                .findBySurveyKindAndTargetScopeId(SurveyKind.COURSE_CLOSING, courseId.toString())
                .orElseThrow()
                .getId();

        submitSurvey(students.get(0), periodId, 5, 5, 5, "Excelente dinamica");
        submitSurvey(students.get(1), periodId, 4, 4, 4, null);
        submitSurvey(students.get(2), periodId, 3, 3, 3, null);
        submitSurvey(students.get(3), periodId, 4, 5, 4, "Muy claro el modulo");
        declineSurvey(students.get(4), periodId);
        declineSurvey(students.get(5), periodId);
        declineSurvey(students.get(6), periodId);

        awaitAnonCount(SurveyKind.COURSE_CLOSING.name(), courseId.toString(), 4L);

        ResponseEntity<Map> insufficientKpis = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(insufficientKpis.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> kpi01Insuff = (Map<String, Object>) insufficientKpis.getBody().get("kpi01CourseCsat");
        assertThat(kpi01Insuff)
                .containsEntry("csatVisible", false)
                .containsEntry("hiddenReason", "INSUFFICIENT_RESPONSES")
                .containsEntry("completedCount", 4)
                .containsEntry("abstentionsCount", 3)
                .containsEntry("minRequiredResponses", 5)
                .containsEntry("globalAverage", null);
        assertThat((List<?>) kpi01Insuff.get("comments")).isEmpty();

        // 4. 5ta respuesta efectiva -> KPI-01 visible (denominador 5, no 8; abstenciones reportadas aparte)
        submitSurvey(students.get(7), periodId, 4, 4, 4, null);
        awaitAnonCount(SurveyKind.COURSE_CLOSING.name(), courseId.toString(), 5L);

        ResponseEntity<Map> visibleKpis = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(visibleKpis.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = visibleKpis.getBody();
        Map<String, Object> kpi01 = (Map<String, Object>) body.get("kpi01CourseCsat");
        assertThat(kpi01)
                .containsEntry("csatVisible", true)
                .containsEntry("completedCount", 5)
                .containsEntry("abstentionsCount", 3)
                .containsEntry("dim1Average", 4.0)
                .containsEntry("dim2Average", 4.2)
                .containsEntry("dim3Average", 4.0)
                .containsEntry("globalAverage", 4.07);
        assertThat((List<String>) kpi01.get("comments"))
                .containsExactlyInAnyOrder("Excelente dinamica", "Muy claro el modulo");

        Map<String, Object> kpi03 = (Map<String, Object>) body.get("kpi03SurveyCompliance");
        assertThat(kpi03)
                .containsEntry("eligibleCount", 8)
                .containsEntry("completedCount", 5)
                .containsEntry("abstentionsCount", 3)
                .containsEntry("responseRatePercent", 100.0)
                .containsEntry("effectiveAnswerPercent", 62.5)
                .containsEntry("abstentionPercent", 37.5);

        Map<String, Object> kpi04 = (Map<String, Object>) body.get("kpi04MandatoryCompletion");
        assertThat(kpi04)
                .containsEntry("mandatoryChallengesCount", 2)
                .containsEntry("mandatoryCompletions", 8)
                .containsEntry("mandatoryCompletionPercent", 50.0)
                .containsEntry("submissionPassRatePercent", 80.0);

        Map<String, Object> kpi05 = (Map<String, Object>) body.get("kpi05AcademicOutcomes");
        assertThat(kpi05)
                .containsEntry("promotionRatePercent", 50.0)
                .containsEntry("regularityOrBetterPercent", 75.0);

        Map<String, Object> kpi06 = (Map<String, Object>) body.get("kpi06RetentionRecovery");
        assertThat(kpi06)
                .containsEntry("retentionRatePercent", 87.5)
                .containsEntry("zeroLivesEpisodes", 1)
                .containsEntry("lifeRecoveriesCompleted", 1)
                .containsEntry("recoverySuccessPercent", 100.0);

        Map<String, Object> kpi07 = (Map<String, Object>) body.get("kpi07AiAutonomyIntegrity");
        assertThat(kpi07)
                .containsEntry("aiEvaluationsCount", 2)
                .containsEntry("averageAiModifierPercent", 7.5)
                .containsEntry("jailbreakIncidentsCount", 1);

        // 5. Subir PAR-18 a 6 via config.parameter.updated -> KPI-01 vuelve a ocultarse (5 < 6)
        projectionService.handleEvent(envelope("config.parameter.updated", Map.of(
                "parameter_code", "PAR-18",
                "new_value", "6",
                "updated_by", adminId.toString(),
                "effective_from", Instant.now().toString()
        )));
        assertThat(parameterCacheReader.getPar18MinSurveyResponses()).isEqualTo(6);

        ResponseEntity<Map> hiddenAfterParUpdate = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/kpis",
                HttpMethod.GET,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat((Map<String, Object>) hiddenAfterParUpdate.getBody().get("kpi01CourseCsat"))
                .containsEntry("csatVisible", false)
                .containsEntry("hiddenReason", "INSUFFICIENT_RESPONSES")
                .containsEntry("minRequiredResponses", 6);

        // Restaurar PAR-18 = 5 y verificar ocultamiento < PAR-18 en KPI-02 (/admin/kpis)
        projectionService.handleEvent(envelope("config.parameter.updated", Map.of(
                "parameter_code", "PAR-18",
                "new_value", "5",
                "updated_by", adminId.toString(),
                "effective_from", Instant.now().toString()
        )));

        String periodCode = "2026-Q2-" + UUID.randomUUID().toString().substring(0, 4);
        ResponseEntity<Map> createdPeriod = restTemplate.exchange(
                "/api/v1/engagement/admin/survey-periods",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("targetScopeId", periodCode, "title", "Plataforma Q2"), headers(adminId, "ADMIN")),
                Map.class
        );
        assertThat(createdPeriod.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID platformPeriodId = UUID.fromString(String.valueOf(createdPeriod.getBody().get("surveyPeriodId")));

        for (int i = 0; i < 4; i++) {
            submitSurvey(students.get(i), platformPeriodId, 4, 4, 4, null);
        }
        declineSurvey(students.get(4), platformPeriodId);
        awaitAnonCount(SurveyKind.PLATFORM_PERIOD.name(), periodCode, 4L);

        ResponseEntity<Map> adminHidden = restTemplate.exchange(
                "/api/v1/engagement/admin/kpis?periodCode=" + periodCode,
                HttpMethod.GET,
                new HttpEntity<>(headers(adminId, "ADMIN")),
                Map.class
        );
        assertThat(adminHidden.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Map<String, Object>) adminHidden.getBody().get("kpi02PlatformCsat"))
                .containsEntry("csatVisible", false)
                .containsEntry("hiddenReason", "INSUFFICIENT_RESPONSES")
                .containsEntry("completedCount", 4)
                .containsEntry("abstentionsCount", 1);

        submitSurvey(students.get(5), platformPeriodId, 5, 5, 5, "Plataforma fluida");
        awaitAnonCount(SurveyKind.PLATFORM_PERIOD.name(), periodCode, 5L);

        ResponseEntity<Map> adminVisible = restTemplate.exchange(
                "/api/v1/engagement/admin/kpis?periodCode=" + periodCode,
                HttpMethod.GET,
                new HttpEntity<>(headers(adminId, "ADMIN")),
                Map.class
        );
        assertThat(adminVisible.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Map<String, Object>) adminVisible.getBody().get("kpi02PlatformCsat"))
                .containsEntry("csatVisible", true)
                .containsEntry("completedCount", 5)
                .containsEntry("abstentionsCount", 1)
                .containsEntry("globalAverage", 4.2);
    }

    private void submitSurvey(UUID userId, UUID periodId, int d1, int d2, int d3, String comment) {
        Map<String, Object> payload = comment != null
                ? Map.of("dim1Score", d1, "dim2Score", d2, "dim3Score", d3, "commentText", comment)
                : Map.of("dim1Score", d1, "dim2Score", d2, "dim3Score", d3);
        ResponseEntity<Map> resp = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(payload, headers(userId, "ALUMNO")),
                Map.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void declineSurvey(UUID userId, UUID periodId) {
        ResponseEntity<Map> resp = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/decline",
                HttpMethod.POST,
                new HttpEntity<>(headers(userId, "ALUMNO")),
                Map.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void awaitAnonCount(String kind, String scopeId, long expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
        while (System.currentTimeMillis() < deadline) {
            if (surveysAnonRepository.countByKindAndScope(kind, scopeId) >= expected) {
                return;
            }
            Thread.sleep(150);
        }
        assertThat(surveysAnonRepository.countByKindAndScope(kind, scopeId))
                .isGreaterThanOrEqualTo(expected);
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

    private HttpHeaders headers(UUID userId, String role) {
        HttpHeaders h = new HttpHeaders();
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role);
        return h;
    }
}
