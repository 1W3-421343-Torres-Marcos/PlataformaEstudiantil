package com.codepath.academic;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseRosterEntryEntity;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.CourseRosterEntryRepository;
import com.codepath.academic.domain.repository.RosterAuditLogRepository;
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

class RosterAndEnrollmentIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    CourseRepository courseRepository;

    @Autowired
    CourseRosterEntryRepository rosterRepository;

    @Autowired
    RosterAuditLogRepository auditRepository;

    @Test
    void supportsRosterCrudLogicalDeleteAndCumulativeCsvWithPartialErrors() {
        UUID profId = UUID.randomUUID();
        UUID courseId = createCourse(profId, "Algoritmos I");

        // Alta manual inicial
        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof@codepath.edu.ar", "PROF-1");
        profHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> added = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "1001", "email", "uno@codepath.edu.ar"), profHeaders),
                Map.class
        );
        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID entryId = UUID.fromString((String) added.getBody().get("id"));

        // CSV mixto: filas validas + duplicado existente + duplicado interno + email invalido + columnas invalidas
        String csv = """
                legajo,email
                1002,dos@codepath.edu.ar
                1001,uno@codepath.edu.ar
                1002,dos.dup@codepath.edu.ar
                1003,email-invalido
                ,sinlegajo@codepath.edu.ar
                solo_una_columna
                1004,cuatro@codepath.edu.ar
                """;
        ResponseEntity<Map> importResp = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster/import-text",
                new HttpEntity<>(Map.of("csvContent", csv), profHeaders),
                Map.class
        );
        assertThat(importResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(importResp.getBody()).containsEntry("processedRows", 7);
        assertThat(importResp.getBody()).containsEntry("importedCount", 2);
        assertThat(importResp.getBody()).containsEntry("duplicateCount", 2);
        assertThat((List<?>) importResp.getBody().get("errors")).hasSize(5);

        // Baja logica conserva registro en PostgreSQL
        ResponseEntity<Void> deleteResp = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roster/" + entryId,
                HttpMethod.DELETE,
                new HttpEntity<>(profHeaders),
                Void.class
        );
        assertThat(deleteResp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        CourseRosterEntryEntity softDeleted = rosterRepository.findById(entryId).orElseThrow();
        assertThat(softDeleted.isActive()).isFalse();
        assertThat(softDeleted.getDeletedAt()).isNotNull();
        assertThat(rosterRepository.countByCourseIdAndActiveTrue(courseId)).isEqualTo(2L);
    }

    @Test
    void validatesInviteCodesBlocksPendingRosterAndAuditsExceptionsVisibleToAdmin() {
        UUID profId = UUID.randomUUID();
        UUID courseId = createCourse(profId, "Sistemas Distribuidos");

        // Activar curso y cargar 1 alumno en padron
        CourseEntity course = courseRepository.findById(courseId).orElseThrow();
        course.activate();
        courseRepository.save(course);

        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof2@codepath.edu.ar", "PROF-2");
        profHeaders.setContentType(MediaType.APPLICATION_JSON);
        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "2001", "email", "valida@codepath.edu.ar"), profHeaders),
                Map.class
        );

        // Regenerar codigo invalida el codigo anterior
        String oldInvite = course.getInviteCode();
        ResponseEntity<Map> regenResp = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/invite-code/regenerate",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(regenResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String newInvite = (String) regenResp.getBody().get("inviteCode");
        assertThat(newInvite).isNotEqualTo(oldInvite);

        UUID studentInRosterId = UUID.randomUUID();
        HttpHeaders studentInHeaders = headers(studentInRosterId, Role.ALUMNO, "valida@codepath.edu.ar", "2001");
        studentInHeaders.setContentType(MediaType.APPLICATION_JSON);

        // Codigo anterior rechazado (404)
        ResponseEntity<Map> oldJoin = restTemplate.postForEntity(
                "/api/v1/academic/enrollments/join",
                new HttpEntity<>(Map.of("inviteCode", oldInvite), studentInHeaders),
                Map.class
        );
        assertThat(oldJoin.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Codigo nuevo -> VALIDATED + acceso permitido
        ResponseEntity<Map> validJoin = restTemplate.postForEntity(
                "/api/v1/academic/enrollments/join",
                new HttpEntity<>(Map.of("inviteCode", newInvite), studentInHeaders),
                Map.class
        );
        assertThat(validJoin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(validJoin.getBody()).containsEntry("status", "VALIDATED");
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_ENROLLMENT_VALIDATED),
                any(EventEnvelope.class)
        );

        ResponseEntity<Map> validAccess = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/access-check",
                HttpMethod.GET,
                new HttpEntity<>(studentInHeaders),
                Map.class
        );
        assertThat(validAccess.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Alumno fuera de padron -> PENDING_ROSTER y bloqueado (403)
        UUID outsideStudentId = UUID.randomUUID();
        HttpHeaders outsideHeaders = headers(outsideStudentId, Role.ALUMNO, "fuera@codepath.edu.ar", "9999");
        outsideHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> pendingJoin = restTemplate.postForEntity(
                "/api/v1/academic/enrollments/join",
                new HttpEntity<>(Map.of("inviteCode", newInvite), outsideHeaders),
                Map.class
        );
        assertThat(pendingJoin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pendingJoin.getBody()).containsEntry("status", "PENDING_ROSTER");
        UUID pendingEnrollmentId = UUID.fromString((String) pendingJoin.getBody().get("id"));
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_ENROLLMENT_PENDING),
                any(EventEnvelope.class)
        );

        ResponseEntity<Map> blockedAccess = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/access-check",
                HttpMethod.GET,
                new HttpEntity<>(outsideHeaders),
                Map.class
        );
        assertThat(blockedAccess.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blockedAccess.getBody()).containsEntry("error", "ENROLLMENT_PENDING_ROSTER_BLOCKED");

        // Excepcion sin motivo rechazada (400)
        ResponseEntity<Map> noReason = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/enrollments/" + pendingEnrollmentId + "/exception",
                new HttpEntity<>(Map.of("reason", "   "), profHeaders),
                Map.class
        );
        assertThat(noReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noReason.getBody()).containsEntry("error", "EXCEPTION_REASON_REQUIRED");

        // Excepcion con motivo habilita acceso y queda visible a ADMIN
        ResponseEntity<Map> granted = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/enrollments/" + pendingEnrollmentId + "/exception",
                new HttpEntity<>(Map.of("reason", "Cambio de comision autorizado por secretaria"), profHeaders),
                Map.class
        );
        assertThat(granted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(granted.getBody()).containsEntry("status", "EXCEPTION_GRANTED");
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_ENROLLMENT_EXCEPTION_GRANTED),
                any(EventEnvelope.class)
        );

        ResponseEntity<Map> unlockedAccess = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/access-check",
                HttpMethod.GET,
                new HttpEntity<>(outsideHeaders),
                Map.class
        );
        assertThat(unlockedAccess.getStatusCode()).isEqualTo(HttpStatus.OK);

        // PROFESOR no puede consultar listado global de excepciones (403); ADMIN si (200)
        ResponseEntity<Map> profAdminEndpoint = restTemplate.exchange(
                "/api/v1/academic/admin/roster-exceptions",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(profAdminEndpoint.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        HttpHeaders adminHeaders = headers(UUID.randomUUID(), Role.ADMIN, "admin@codepath.local", null);
        ResponseEntity<List> adminExceptions = restTemplate.exchange(
                "/api/v1/academic/admin/roster-exceptions",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                List.class
        );
        assertThat(adminExceptions.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminExceptions.getBody()).isNotEmpty();

        // Alumno adicional fuera de padron aprobado via incorporacion al padron
        UUID secondOutsideId = UUID.randomUUID();
        HttpHeaders secondOutsideHeaders = headers(secondOutsideId, Role.ALUMNO, "tardio@codepath.edu.ar", "9998");
        secondOutsideHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> secondPending = restTemplate.postForEntity(
                "/api/v1/academic/enrollments/join",
                new HttpEntity<>(Map.of("inviteCode", newInvite), secondOutsideHeaders),
                Map.class
        );
        UUID secondPendingId = UUID.fromString((String) secondPending.getBody().get("id"));

        ResponseEntity<List> myEnrollmentsBefore = restTemplate.exchange(
                "/api/v1/academic/enrollments/mine",
                HttpMethod.GET,
                new HttpEntity<>(secondOutsideHeaders),
                List.class
        );
        assertThat(myEnrollmentsBefore.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(myEnrollmentsBefore.getBody()).hasSize(1);
        assertThat((Map<String, Object>) myEnrollmentsBefore.getBody().get(0))
                .containsEntry("enrollmentStatus", "PENDING_ROSTER")
                .containsEntry("courseTitle", "Sistemas Distribuidos");

        ResponseEntity<Map> approvedViaRoster = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/enrollments/" + secondPendingId + "/approve-roster",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(approvedViaRoster.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approvedViaRoster.getBody()).containsEntry("status", "VALIDATED");

        ResponseEntity<List> myEnrollmentsAfter = restTemplate.exchange(
                "/api/v1/academic/enrollments/mine",
                HttpMethod.GET,
                new HttpEntity<>(secondOutsideHeaders),
                List.class
        );
        assertThat(myEnrollmentsAfter.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(myEnrollmentsAfter.getBody()).hasSize(1);
        assertThat((Map<String, Object>) myEnrollmentsAfter.getBody().get(0))
                .containsEntry("enrollmentStatus", "VALIDATED");

        // Curso ARCHIVED invalida codigo de invitacion y bloquea cambios en padron
        CourseEntity toArchive = courseRepository.findById(courseId).orElseThrow();
        toArchive.archive(Instant.now());
        courseRepository.save(toArchive);

        HttpHeaders thirdStudentHeaders = headers(UUID.randomUUID(), Role.ALUMNO, "nuevo@codepath.edu.ar", "9997");
        thirdStudentHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> joinArchived = restTemplate.postForEntity(
                "/api/v1/academic/enrollments/join",
                new HttpEntity<>(Map.of("inviteCode", newInvite), thirdStudentHeaders),
                Map.class
        );
        assertThat(joinArchived.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(joinArchived.getBody()).containsEntry("error", "COURSE_ARCHIVED_INVITE_INVALID");

        ResponseEntity<Map> addToArchivedRoster = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "3001", "email", "blocked@codepath.edu.ar"), profHeaders),
                Map.class
        );
        assertThat(addToArchivedRoster.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(addToArchivedRoster.getBody()).containsEntry("error", "COURSE_ARCHIVED_READ_ONLY");
    }

    private UUID createCourse(UUID professorId, String title) {
        HttpHeaders profHeaders = headers(professorId, Role.PROFESOR, "prof@codepath.edu.ar", "PROF-0");
        profHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> resp = restTemplate.postForEntity(
                "/api/v1/academic/courses",
                new HttpEntity<>(Map.of("code", "INF-101", "title", title, "description", "Curso F1.4"), profHeaders),
                Map.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return UUID.fromString((String) resp.getBody().get("id"));
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        if (email != null) {
            headers.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        }
        if (legajo != null) {
            headers.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        }
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return headers;
    }
}
