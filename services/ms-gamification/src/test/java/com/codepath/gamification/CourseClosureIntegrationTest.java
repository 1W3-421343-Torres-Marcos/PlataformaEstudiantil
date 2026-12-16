package com.codepath.gamification;

import com.codepath.gamification.domain.repository.CourseClosureAuditRepository;
import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

class CourseClosureIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Autowired
    private CourseClosureAuditRepository auditRepository;

    @BeforeEach
    void setUp() {
        reset(rabbitTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesCompleteClosureReeditingWhenActiveAuditSanitizedCsvAndArchivedLock() {
        UUID profId = UUID.randomUUID();
        UUID otherProfId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();

        walletLedgerService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Cierre Academico F2.4",
                "status", "ACTIVE"
        )));

        // Inscribir 2 alumnos, incluyendo uno con legajo peligroso para CSV Formula Injection
        walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", s1.toString(),
                "legajo", "=CMD|' /C calc'!A0",
                "email", "alu1@codepath.edu.ar"
        )));
        walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", s2.toString(),
                "legajo", "42102",
                "email", "+alu2@codepath.edu.ar"
        )));

        // 1. Hook interno requiere X-Gateway-Secret (401 sin secreto) y devuelve confirmed=false antes de confirmar
        ResponseEntity<Map> unauthInternal = restTemplate.getForEntity(
                "/api/v1/gamification/internal/courses/" + courseId + "/closure-status",
                Map.class
        );
        assertThat(unauthInternal.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        HttpHeaders internalHeaders = new HttpHeaders();
        internalHeaders.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        ResponseEntity<Map> initialStatus = restTemplate.exchange(
                "/api/v1/gamification/internal/courses/" + courseId + "/closure-status",
                HttpMethod.GET,
                new HttpEntity<>(internalHeaders),
                Map.class
        );
        assertThat(initialStatus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initialStatus.getBody()).containsEntry("confirmed", false);

        HttpHeaders profHeaders = headers(profId, "PROFESOR");

        // 2. Otro profesor no titular rechazado (403)
        ResponseEntity<Map> forbiddenClosure = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.GET,
                new HttpEntity<>(headers(otherProfId, "PROFESOR")),
                Map.class
        );
        assertThat(forbiddenClosure.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 3. Confirmacion parcial -> 400 INCOMPLETE_COURSE_CLOSURE; estado invalido -> 400 INVALID_FINAL_ACADEMIC_STATUS
        ResponseEntity<Map> incompletePut = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("grades", List.of(
                        Map.of("studentUserId", s1.toString(), "finalAcademicStatus", "PROMOCIONADO")
                )), profHeaders),
                Map.class
        );
        assertThat(incompletePut.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(incompletePut.getBody()).containsEntry("error", "INCOMPLETE_COURSE_CLOSURE");

        ResponseEntity<Map> invalidStatusPut = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("grades", List.of(
                        Map.of("studentUserId", s1.toString(), "finalAcademicStatus", "APROBADO_INVENTADO"),
                        Map.of("studentUserId", s2.toString(), "finalAcademicStatus", "REGULAR")
                )), profHeaders),
                Map.class
        );
        assertThat(invalidStatusPut.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidStatusPut.getBody()).containsEntry("error", "INVALID_FINAL_ACADEMIC_STATUS");

        // 4. Confirmacion completa 100% -> confirmed=true, auditoria y course.grades.confirmed
        ResponseEntity<Map> confirmedPut = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("grades", List.of(
                        Map.of("studentUserId", s1.toString(), "finalAcademicStatus", "PROMOCIONADO"),
                        Map.of("studentUserId", s2.toString(), "finalAcademicStatus", "REGULAR")
                )), profHeaders),
                Map.class
        );
        assertThat(confirmedPut.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(confirmedPut.getBody())
                .containsEntry("confirmed", true)
                .containsEntry("totalStudents", 2)
                .containsEntry("pendingCount", 0);

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(GamificationEventPublisher.ROUTING_COURSE_GRADES_CONFIRMED),
                any(EventEnvelope.class)
        );
        assertThat(auditRepository.findByCourseIdOrderByCreatedAtDesc(courseId)).hasSize(1);

        ResponseEntity<Map> confirmedStatus = restTemplate.exchange(
                "/api/v1/gamification/internal/courses/" + courseId + "/closure-status",
                HttpMethod.GET,
                new HttpEntity<>(internalHeaders),
                Map.class
        );
        assertThat(confirmedStatus.getBody()).containsEntry("confirmed", true);

        // 5. Re-edicion permitida mientras siga ACTIVE
        ResponseEntity<Map> reEditedPut = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("grades", List.of(
                        Map.of("studentUserId", s1.toString(), "finalAcademicStatus", "REGULAR"),
                        Map.of("studentUserId", s2.toString(), "finalAcademicStatus", "ABANDONO")
                )), profHeaders),
                Map.class
        );
        assertThat(reEditedPut.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(auditRepository.findByCourseIdOrderByCreatedAtDesc(courseId)).hasSize(2);

        // 6. Exportacion CSV (UTF-8 BOM + anti formula injection) y JSON
        ResponseEntity<byte[]> csvResp = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure/export?format=csv",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                byte[].class
        );
        assertThat(csvResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        byte[] csvBytes = csvResp.getBody();
        assertThat(csvBytes).isNotNull();
        // UTF-8 BOM: EF BB BF
        assertThat(csvBytes[0]).isEqualTo((byte) 0xEF);
        assertThat(csvBytes[1]).isEqualTo((byte) 0xBB);
        assertThat(csvBytes[2]).isEqualTo((byte) 0xBF);
        String csvText = new String(csvBytes, StandardCharsets.UTF_8);
        assertThat(csvText).contains("'=CMD|' /C calc'!A0");
        assertThat(csvText).contains("'+alu2@codepath.edu.ar");
        assertThat(csvText).contains("ABANDONO");

        ResponseEntity<Map> jsonResp = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure/export?format=json",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(jsonResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jsonResp.getBody()).containsEntry("confirmed", true);

        // 7. Si entra un nuevo alumno sin nota -> closure-status vuelve a false hasta re-confirmar
        UUID s3 = UUID.randomUUID();
        walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", s3.toString(),
                "legajo", "42103",
                "email", "alu3@codepath.edu.ar"
        )));
        ResponseEntity<Map> invalidatedStatus = restTemplate.exchange(
                "/api/v1/gamification/internal/courses/" + courseId + "/closure-status",
                HttpMethod.GET,
                new HttpEntity<>(internalHeaders),
                Map.class
        );
        assertThat(invalidatedStatus.getBody()).containsEntry("confirmed", false);

        // 8. Tras archivar el curso -> PUT /closure devuelve 409 COURSE_ARCHIVED_READ_ONLY
        walletLedgerService.handleEvent(envelope("course.archived", Map.of(
                "course_id", courseId.toString(),
                "archived_at", Instant.now().toString()
        )));
        ResponseEntity<Map> archivedPut = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("grades", List.of(
                        Map.of("studentUserId", s1.toString(), "finalAcademicStatus", "REGULAR"),
                        Map.of("studentUserId", s2.toString(), "finalAcademicStatus", "ABANDONO"),
                        Map.of("studentUserId", s3.toString(), "finalAcademicStatus", "NO_REGULAR")
                )), profHeaders),
                Map.class
        );
        assertThat(archivedPut.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(archivedPut.getBody()).containsEntry("error", "COURSE_ARCHIVED_READ_ONLY");
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesCourseClosingSurveyGateOnStudentFinalResult() {
        UUID profId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        walletLedgerService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Gate CSAT F4.1",
                "status", "ACTIVE"
        )));
        walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "legajo", "44100",
                "email", "gate@codepath.edu.ar"
        )));

        HttpHeaders studentHeaders = headers(studentId, "ALUMNO");

        // Antes de confirmar notas -> gradesConfirmed=false, sin bloqueo 403
        ResponseEntity<Map> preClosure = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/my-closure",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(preClosure.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(preClosure.getBody()).containsEntry("gradesConfirmed", false);

        // Confirmar cierre -> alumno queda bloqueado con 403 SURVEY_GATE_REQUIRED
        ResponseEntity<Map> confirmedPut = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/closure",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("grades", List.of(
                        Map.of("studentUserId", studentId.toString(), "finalAcademicStatus", "PROMOCIONADO")
                )), headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(confirmedPut.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> blockedClosure = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/my-closure",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(blockedClosure.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blockedClosure.getBody()).containsEntry("error", "SURVEY_GATE_REQUIRED");

        // Encuesta PLATFORM_30D NO debe desbloquear el gate del curso
        walletLedgerService.handleEvent(envelope("survey.completed", Map.of(
                "survey_period_id", UUID.randomUUID().toString(),
                "survey_kind", "PLATFORM_30D",
                "target_scope_id", "PLATFORM_30D",
                "user_id", studentId.toString(),
                "gate_satisfied", true
        )));
        ResponseEntity<Map> stillBlocked = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/my-closure",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(stillBlocked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(stillBlocked.getBody()).containsEntry("error", "SURVEY_GATE_REQUIRED");

        // Encuesta COURSE_CLOSING con course_id si desbloquea -> 200 OK con nota final
        walletLedgerService.handleEvent(envelope("survey.completed", Map.of(
                "survey_period_id", UUID.randomUUID().toString(),
                "survey_kind", "COURSE_CLOSING",
                "target_scope_id", courseId.toString(),
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "gate_satisfied", true
        )));
        ResponseEntity<Map> unlocked = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/my-closure",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(unlocked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(unlocked.getBody())
                .containsEntry("gradesConfirmed", true)
                .containsEntry("surveyGateSatisfied", true)
                .containsEntry("finalAcademicStatus", "PROMOCIONADO");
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
