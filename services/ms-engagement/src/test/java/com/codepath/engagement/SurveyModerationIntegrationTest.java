package com.codepath.engagement;

import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.repository.SurveyCompletionRepository;
import com.codepath.engagement.domain.repository.SurveyPeriodRepository;
import com.codepath.engagement.domain.service.EngagementProjectionService;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository;
import com.codepath.engagement.messaging.EventEnvelope;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SurveyModerationIntegrationTest extends AbstractEngagementIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EngagementProjectionService projectionService;

    @Autowired
    private SurveyPeriodRepository surveyPeriodRepository;

    @Autowired
    private SurveyCompletionRepository surveyCompletionRepository;

    @Autowired
    private SurveysAnonRepository surveysAnonRepository;

    @BeforeEach
    void setUp() {
        resetMockModeration();
    }

    @Test
    @SuppressWarnings("unchecked")
    void blocksToxicExtremeCommentAllowsCleanRewriteAndReturns503WhenAiDown() throws Exception {
        UUID courseId = UUID.randomUUID();
        UUID professorId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        projectionService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", professorId.toString(),
                "title", "Moderacion Anonima F5.4",
                "status", "ACTIVE"
        )));
        projectionService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "legajo", "40" + studentId.toString().substring(0, 4),
                "email", studentId.toString().substring(0, 6) + "@codepath.edu.ar"
        )));
        projectionService.handleEvent(envelope("course.grades.confirmed", Map.of(
                "course_id", courseId.toString(),
                "confirmed_by", professorId.toString(),
                "total_students", 1,
                "status_counts", Map.of("PROMOCIONADO", 1, "REGULAR", 0, "NO_REGULAR", 0, "ABANDONO", 0),
                "confirmed_at", Instant.now().toString()
        )));

        UUID periodId = surveyPeriodRepository
                .findBySurveyKindAndTargetScopeId(SurveyKind.COURSE_CLOSING, courseId.toString())
                .orElseThrow()
                .getId();

        // 1. Comentario 1* bloqueado por Moderador IA -> 422, sin persistir en ninguna BD
        MOCK_MODERATION_RESPONSE.set(new MockModerationResponse(
                200,
                "{\"allowed\":false,\"severity\":\"MEDIUM\",\"categories\":[\"CONVIVENCIA\"],\"userMessageKey\":\"moderation.blocked.conduct\"}"
        ));
        ResponseEntity<Map> blockedResp = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "dim1Score", 1,
                        "dim2Score", 3,
                        "dim3Score", 4,
                        "commentText", "Comentario agresivo de prueba"
                ), headers(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(blockedResp.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(blockedResp.getBody()).containsEntry("error", "SURVEY_COMMENT_MODERATION_BLOCKED");
        assertThat(LAST_MODERATION_SECRET.get()).isEqualTo(GATEWAY_SECRET);
        assertThat(LAST_MODERATION_BODY.get())
                .contains("\"context\":\"SURVEY_COMMENT\"")
                .doesNotContain("courseId")
                .doesNotContain("userId")
                .doesNotContain("user_id")
                .doesNotContain(studentId.toString())
                .doesNotContain(courseId.toString());

        assertThat(surveyCompletionRepository.existsBySurveyPeriodIdAndUserId(periodId, studentId)).isFalse();
        assertThat(surveysAnonRepository.countByKindAndScope(SurveyKind.COURSE_CLOSING.name(), courseId.toString())).isZero();

        // 2. Caida de ms-ai -> 503 MODERATION_SERVICE_UNAVAILABLE, sin persistir
        MOCK_MODERATION_RESPONSE.set(new MockModerationResponse(500, "{\"error\":\"INTERNAL\"}"));
        ResponseEntity<Map> downResp = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "dim1Score", 5,
                        "dim2Score", 5,
                        "dim3Score", 4,
                        "commentText", "Excelente curso pero falla servicio"
                ), headers(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(downResp.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(downResp.getBody()).containsEntry("error", "MODERATION_SERVICE_UNAVAILABLE");
        assertThat(surveyCompletionRepository.existsBySurveyPeriodIdAndUserId(periodId, studentId)).isFalse();

        // 3. Reescritura respetuosa -> 200 OK y se ingesta anonimamente
        resetMockModeration();
        ResponseEntity<Map> okResp = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "dim1Score", 1,
                        "dim2Score", 3,
                        "dim3Score", 4,
                        "commentText", "Seria util contar con mas tiempo para las practicas de laboratorio."
                ), headers(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(okResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(surveyCompletionRepository.existsBySurveyPeriodIdAndUserId(periodId, studentId)).isTrue();

        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
        while (System.currentTimeMillis() < deadline
                && surveysAnonRepository.countByKindAndScope(SurveyKind.COURSE_CLOSING.name(), courseId.toString()) < 1) {
            Thread.sleep(150);
        }
        assertThat(surveysAnonRepository.countByKindAndScope(SurveyKind.COURSE_CLOSING.name(), courseId.toString()))
                .isEqualTo(1L);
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
