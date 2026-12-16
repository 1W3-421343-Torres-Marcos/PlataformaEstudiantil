package com.codepath.engagement;

import com.codepath.engagement.domain.model.SurveyCompletionEntity;
import com.codepath.engagement.domain.model.SurveyCompletionStatus;
import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.repository.SurveyCompletionRepository;
import com.codepath.engagement.domain.repository.SurveyPeriodRepository;
import com.codepath.engagement.domain.service.EngagementProjectionService;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository;
import com.codepath.engagement.messaging.EngagementEventPublisher;
import com.codepath.engagement.messaging.EngagementRabbitConfig;
import com.codepath.engagement.messaging.EventEnvelope;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class AnonymousSurveyIntegrationTest extends AbstractEngagementIntegrationTest {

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

    @Autowired
    @Qualifier("surveysAnonJdbcTemplate")
    private NamedParameterJdbcTemplate anonJdbcTemplate;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Test
    void verifiesZeroFkZeroUserIdZeroTimestampInSurveysAnonSchema() {
        Integer fkCount = anonJdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_name = 'anonymous_survey_responses' AND constraint_type = 'FOREIGN KEY'
                """,
                Map.of(),
                Integer.class
        );
        assertThat(fkCount).isZero();

        List<Map<String, Object>> columns = anonJdbcTemplate.queryForList(
                """
                SELECT column_name, data_type
                FROM information_schema.columns
                WHERE table_name = 'anonymous_survey_responses'
                """,
                Map.of()
        );
        assertThat(columns).isNotEmpty();
        for (Map<String, Object> col : columns) {
            String name = String.valueOf(col.get("column_name")).toLowerCase();
            String dataType = String.valueOf(col.get("data_type")).toLowerCase();
            assertThat(name).doesNotContain("user").doesNotContain("author")
                    .doesNotContain("email").doesNotContain("legajo").doesNotContain("correlation");
            assertThat(dataType).doesNotContain("timestamp").doesNotContain("time");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesCsatRulesBatchShuffleAnonIsolationAndPoisonMessageContainment() throws Exception {
        UUID courseId = UUID.randomUUID();
        UUID professorId = UUID.randomUUID();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID s3 = UUID.randomUUID();
        UUID outsider = UUID.randomUUID();

        projectionService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", professorId.toString(),
                "title", "Arquitectura Distribuida F4",
                "status", "ACTIVE"
        )));
        for (UUID student : List.of(s1, s2, s3)) {
            projectionService.handleEvent(envelope("course.enrollment.validated", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", student.toString(),
                    "legajo", "40" + student.toString().substring(0, 4),
                    "email", student.toString().substring(0, 6) + "@codepath.edu.ar"
            )));
        }
        projectionService.handleEvent(envelope("course.grades.confirmed", Map.of(
                "course_id", courseId.toString(),
                "confirmed_by", professorId.toString(),
                "total_students", 3,
                "status_counts", Map.of("PROMOCIONADO", 2, "REGULAR", 1, "NO_REGULAR", 0, "ABANDONO", 0),
                "confirmed_at", Instant.now().toString()
        )));

        UUID periodId = surveyPeriodRepository
                .findBySurveyKindAndTargetScopeId(SurveyKind.COURSE_CLOSING, courseId.toString())
                .orElseThrow()
                .getId();

        // 1. Alumno no matriculado no puede responder encuesta de ese curso (403)
        ResponseEntity<Map> outsiderResp = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("dim1Score", 4, "dim2Score", 4, "dim3Score", 4), headers(outsider, "ALUMNO")),
                Map.class
        );
        assertThat(outsiderResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(outsiderResp.getBody()).containsEntry("error", "SURVEY_ENROLLMENT_REQUIRED");

        // 2. Extremo 5* sin comentario -> 400 EXTREME_SCORE_COMMENT_REQUIRED
        ResponseEntity<Map> missingComment = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("dim1Score", 5, "dim2Score", 4, "dim3Score", 4, "commentText", "   "),
                        headers(s1, "ALUMNO")),
                Map.class
        );
        assertThat(missingComment.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missingComment.getBody()).containsEntry("error", "EXTREME_SCORE_COMMENT_REQUIRED");

        // 3. s1 responde con comentario -> COMPLETED + lote anonimo hacia db_surveys_anon
        ResponseEntity<Map> s1Submit = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "dim1Score", 5,
                        "dim2Score", 4,
                        "dim3Score", 5,
                        "commentText", "Excelente curso y practicas"
                ), headers(s1, "ALUMNO")),
                Map.class
        );
        assertThat(s1Submit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(s1Submit.getBody()).containsEntry("status", "COMPLETED").containsEntry("gateSatisfied", true);

        // Duplicado -> 409 SURVEY_ALREADY_ANSWERED
        ResponseEntity<Map> duplicate = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("dim1Score", 3, "dim2Score", 3, "dim3Score", 3), headers(s1, "ALUMNO")),
                Map.class
        );
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody()).containsEntry("error", "SURVEY_ALREADY_ANSWERED");

        // 4. s2 declina ("prefiero no responder") -> DECLINED, gateSatisfied=true, 0 filas en db_surveys_anon
        ResponseEntity<Map> s2Decline = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/decline",
                HttpMethod.POST,
                new HttpEntity<>(headers(s2, "ALUMNO")),
                Map.class
        );
        assertThat(s2Decline.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(s2Decline.getBody()).containsEntry("status", "DECLINED").containsEntry("gateSatisfied", true);

        // 5. s3 responde neutro 3/4/3 sin comentario
        ResponseEntity<Map> s3Submit = restTemplate.exchange(
                "/api/v1/engagement/surveys/" + periodId + "/submit",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("dim1Score", 3, "dim2Score", 4, "dim3Score", 3), headers(s3, "ALUMNO")),
                Map.class
        );
        assertThat(s3Submit.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Esperar al worker batch nativo de Spring AMQP
        awaitAnonCount(SurveyKind.COURSE_CLOSING.name(), courseId.toString(), 2L);

        List<SurveysAnonRepository.AnonymousSurveyRow> anonRows = surveysAnonRepository
                .findByKindAndScope(SurveyKind.COURSE_CLOSING.name(), courseId.toString());
        assertThat(anonRows).hasSize(2);
        assertThat(anonRows).allSatisfy(row ->
                assertThat(row.batchWindow()).matches("\\d{4}-\\d{2}-\\d{2}")
        );

        // db_engagement solo guarda cumplimiento, nunca puntajes
        SurveyCompletionEntity s2Completion = surveyCompletionRepository
                .findBySurveyPeriodIdAndUserId(periodId, s2)
                .orElseThrow();
        assertThat(s2Completion.getStatus()).isEqualTo(SurveyCompletionStatus.DECLINED);

        // Estado del gate para s2
        ResponseEntity<Map> s2Status = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/survey-status",
                HttpMethod.GET,
                new HttpEntity<>(headers(s2, "ALUMNO")),
                Map.class
        );
        assertThat(s2Status.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(s2Status.getBody())
                .containsEntry("surveyRequired", true)
                .containsEntry("gateSatisfied", true)
                .containsEntry("completionStatus", "DECLINED");

        // 6. Poison message junto con un mensaje valido en el mismo lote no contamina al valido
        String isolatedScope = "POISON-ISOLATION-" + UUID.randomUUID();
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        Message poison = new Message("{bad-json".getBytes(StandardCharsets.UTF_8), props);
        rabbitTemplate.send("codepath.events", EngagementEventPublisher.ROUTING_SURVEY_ANON_INGEST, poison);

        String validJson = """
                {"payload":{"survey_kind":"PLATFORM_PERIOD","target_scope_id":"%s","batch_window":"2026-12-16","dim_1_score":4,"dim_2_score":4,"dim_3_score":4}}
                """.formatted(isolatedScope);
        rabbitTemplate.send("codepath.events", EngagementEventPublisher.ROUTING_SURVEY_ANON_INGEST,
                new Message(validJson.getBytes(StandardCharsets.UTF_8), props));

        awaitAnonCount(SurveyKind.PLATFORM_PERIOD.name(), isolatedScope, 1L);
        Message dlqMsg = rabbitTemplate.receive(EngagementRabbitConfig.QUEUE_SURVEY_ANON_DLQ, 2000);
        assertThat(dlqMsg).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void exposesPlatform30dSurveyOnlyAfterThirtyDaysFromRegistration() {
        UUID oldUser = UUID.randomUUID();
        UUID recentUser = UUID.randomUUID();

        projectionService.handleEvent(envelope("user.registered", Map.of(
                "user_id", oldUser.toString(),
                "username", "olduser",
                "email", "old@codepath.edu.ar",
                "role", "ALUMNO",
                "registered_at", Instant.now().minus(31, ChronoUnit.DAYS).toString()
        )));
        projectionService.handleEvent(envelope("user.registered", Map.of(
                "user_id", recentUser.toString(),
                "username", "newuser",
                "email", "new@codepath.edu.ar",
                "role", "ALUMNO",
                "registered_at", Instant.now().minus(5, ChronoUnit.DAYS).toString()
        )));

        ResponseEntity<List> oldPending = restTemplate.exchange(
                "/api/v1/engagement/surveys/pending",
                HttpMethod.GET,
                new HttpEntity<>(headers(oldUser, "ALUMNO")),
                List.class
        );
        assertThat(oldPending.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(oldPending.getBody()).anySatisfy(item ->
                assertThat((Map<String, Object>) item).containsEntry("surveyKind", "PLATFORM_30D")
        );

        ResponseEntity<List> recentPending = restTemplate.exchange(
                "/api/v1/engagement/surveys/pending",
                HttpMethod.GET,
                new HttpEntity<>(headers(recentUser, "ALUMNO")),
                List.class
        );
        assertThat(recentPending.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(recentPending.getBody()).noneSatisfy(item ->
                assertThat((Map<String, Object>) item).containsEntry("surveyKind", "PLATFORM_30D")
        );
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
