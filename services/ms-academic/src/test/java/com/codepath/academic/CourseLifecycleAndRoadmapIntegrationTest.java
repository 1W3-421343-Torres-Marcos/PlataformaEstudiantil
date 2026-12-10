package com.codepath.academic;

import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.repository.ProcessedEventRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.messaging.ConfigParameterUpdatedHandler;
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

class CourseLifecycleAndRoadmapIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    StudentCourseXpRepository xpRepository;

    @Autowired
    ConfigParameterUpdatedHandler configParameterUpdatedHandler;

    @Autowired
    ParameterCacheReader parameterCacheReader;

    @Autowired
    ProcessedEventRepository processedEventRepository;

    @Test
    void enforcesTemplatesBlockingHooksLinearXpUnlockingAndArchivedReadOnly() {
        UUID profId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof.f15@codepath.edu.ar", "PROF-15");
        HttpHeaders adminHeaders = headers(adminId, Role.ADMIN, "admin@codepath.local", null);

        // 1. Listar templates disponibles
        ResponseEntity<List> templates = restTemplate.exchange(
                "/api/v1/academic/templates",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                List.class
        );
        assertThat(templates.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(templates.getBody()).hasSize(3);

        // 2. Crear curso desde template ALGORITMOS_BASE (3 secciones con 0, 500, 1000 XP)
        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of(
                        "templateCode", "ALGORITMOS_BASE",
                        "code", "ALG-2026",
                        "title", "Algoritmos Avanzados"
                ), profHeaders),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).containsEntry("status", "DRAFT");
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));
        String inviteCode = (String) created.getBody().get("inviteCode");

        // 3. No permite activar sin padron (409)
        AI_CALIBRATION_APPROVED.set(true);
        ResponseEntity<Map> noRoster = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/activate",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(noRoster.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(noRoster.getBody()).containsEntry("error", "COURSE_ROSTER_REQUIRED");

        // Cargar padron
        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "5001", "email", "alu.f15@codepath.edu.ar"), profHeaders),
                Map.class
        );

        // 4. Sin calibracion aprobada en ms-ai rechaza activacion INCLUSO para ADMIN (sin override)
        AI_CALIBRATION_APPROVED.set(false);
        ResponseEntity<Map> adminBlocked = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/activate",
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(adminBlocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(adminBlocked.getBody()).containsEntry("error", "AI_CALIBRATION_REQUIRED");

        // 5. Con calibracion aprobada activa y publica course.activated
        AI_CALIBRATION_APPROVED.set(true);
        ResponseEntity<Map> activated = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/activate",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(activated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(activated.getBody()).containsEntry("status", "ACTIVE");
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_COURSE_ACTIVATED),
                any(EventEnvelope.class)
        );

        // 6. Curso activo sigue siendo editable: agregar nodo en seccion 0
        UUID studentId = UUID.randomUUID();
        HttpHeaders studentHeaders = headers(studentId, Role.ALUMNO, "alu.f15@codepath.edu.ar", "5001");
        restTemplate.postForEntity(
                "/api/v1/academic/enrollments/join",
                new HttpEntity<>(Map.of("inviteCode", inviteCode), studentHeaders),
                Map.class
        );

        ResponseEntity<Map> roadmapInit = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(roadmapInit.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> sectionsInit = (List<Map<String, Object>>) roadmapInit.getBody().get("sections");
        assertThat(sectionsInit).hasSize(3);
        assertThat(sectionsInit.get(0)).containsEntry("unlocked", true).containsEntry("status", "AVAILABLE");
        assertThat(sectionsInit.get(1)).containsEntry("unlocked", false).containsEntry("status", "LOCKED")
                .containsEntry("unlockXpThreshold", 500);
        assertThat(sectionsInit.get(2)).containsEntry("unlocked", false).containsEntry("status", "LOCKED")
                .containsEntry("unlockXpThreshold", 1000);

        UUID section0Id = UUID.fromString((String) sectionsInit.get(0).get("id"));
        ResponseEntity<Map> addedNode = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + section0Id + "/nodes",
                new HttpEntity<>(Map.of("title", "Desafio Intro", "orderIndex", 0, "mandatory", true), profHeaders),
                Map.class
        );
        assertThat(addedNode.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // 7. Alumno supera umbral XP (500) -> seccion 1 se desbloquea mientras seccion 2 (1000) sigue bloqueada
        xpRepository.save(StudentCourseXpEntity.create(courseId, studentId, 500, Instant.now()));
        ResponseEntity<Map> roadmap500 = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        List<Map<String, Object>> sections500 = (List<Map<String, Object>>) roadmap500.getBody().get("sections");
        assertThat(sections500.get(1)).containsEntry("unlocked", true).containsEntry("status", "AVAILABLE");
        assertThat(sections500.get(2)).containsEntry("unlocked", false).containsEntry("status", "LOCKED");

        // 8. Consumidor idempotente de config.parameter.updated (PAR-08 -> 750) actualiza cache Redis
        UUID eventId = UUID.randomUUID();
        EventEnvelope par08Event = new EventEnvelope(
                eventId,
                "config.parameter.updated",
                "1.0",
                Instant.now(),
                UUID.randomUUID().toString(),
                "ms-iam-config",
                Map.of("parameter_code", "PAR-08", "new_value", "750")
        );
        assertThat(configParameterUpdatedHandler.handleEvent(par08Event)).isTrue();
        assertThat(configParameterUpdatedHandler.handleEvent(par08Event)).isFalse(); // idempotencia
        assertThat(processedEventRepository.existsById(eventId)).isTrue();
        assertThat(parameterCacheReader.getPar08SectionXpThreshold()).isEqualTo(750);

        // Nueva seccion sin threshold explicito toma orderIndex * PAR-08 actualizado (3 * 750 = 2250)
        ResponseEntity<Map> sec3 = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections",
                new HttpEntity<>(Map.of("title", "Modulo Extra", "orderIndex", 3), profHeaders),
                Map.class
        );
        assertThat(sec3.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(sec3.getBody()).containsEntry("unlockXpThreshold", 2250);

        // 9. Bloqueos de archivo: scores diferidos pendientes y notas no confirmadas
        AI_PENDING_DEFERRED.set(true);
        GAMIFICATION_GRADES_CONFIRMED.set(false);
        ResponseEntity<Map> deferredBlock = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/archive",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(deferredBlock.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(deferredBlock.getBody()).containsEntry("error", "PENDING_DEFERRED_AI_SCORES");

        AI_PENDING_DEFERRED.set(false);
        ResponseEntity<Map> gradesBlock = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/archive",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(gradesBlock.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(gradesBlock.getBody()).containsEntry("error", "FINAL_GRADES_NOT_CONFIRMED");

        // Archivo exitoso cuando ambos hooks aprueban
        GAMIFICATION_GRADES_CONFIRMED.set(true);
        ResponseEntity<Map> archived = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/archive",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(archived.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(archived.getBody()).containsEntry("status", "ARCHIVED");
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_COURSE_ARCHIVED),
                any(EventEnvelope.class)
        );

        // Curso ARCHIVED queda estrictamente solo lectura
        ResponseEntity<Map> roadmapArchived = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(roadmapArchived.getBody()).containsEntry("readOnly", true);

        ResponseEntity<Map> writeArchived = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections",
                new HttpEntity<>(Map.of("title", "No debe permitirse", "orderIndex", 4), profHeaders),
                Map.class
        );
        assertThat(writeArchived.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(writeArchived.getBody()).containsEntry("error", "COURSE_ARCHIVED_READ_ONLY");
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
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
