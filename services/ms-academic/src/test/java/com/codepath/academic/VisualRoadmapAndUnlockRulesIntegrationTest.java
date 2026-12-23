package com.codepath.academic;

import com.codepath.academic.messaging.BadgeAwardedHandler;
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
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VisualRoadmapAndUnlockRulesIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private BadgeAwardedHandler badgeAwardedHandler;

    @Test
    void validatesDagCycleMultiRuleUnlocksAndBestPracticesInActiveCourse() {
        UUID profId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        HttpHeaders profHeaders = headers(profId, Role.PROFESOR, "prof.f52@codepath.edu.ar", "PROF-52");
        HttpHeaders stuHeaders = headers(studentId, Role.ALUMNO, "alu.f52@codepath.edu.ar", "5201");

        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso Grafo F5.2"), profHeaders),
                Map.class
        );
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));
        String inviteCode = (String) created.getBody().get("inviteCode");

        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "5201", "email", "alu.f52@codepath.edu.ar"), profHeaders), Map.class);
        AI_CALIBRATION_APPROVED.set(true);
        restTemplate.postForEntity("/api/v1/academic/courses/" + courseId + "/activate", new HttpEntity<>(profHeaders), Map.class);
        restTemplate.postForEntity("/api/v1/academic/enrollments/join", new HttpEntity<>(Map.of("inviteCode", inviteCode), stuHeaders), Map.class);

        ResponseEntity<Map> roadmap = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap", HttpMethod.GET, new HttpEntity<>(profHeaders), Map.class);
        List<Map<String, Object>> sections = (List<Map<String, Object>>) roadmap.getBody().get("sections");
        String s0 = (String) sections.get(0).get("id");
        String s1 = (String) sections.get(1).get("id");
        String s2 = (String) sections.get(2).get("id");

        // 1. Ciclo DFS rechazado con 400 ROADMAP_CYCLE_DETECTED
        ResponseEntity<Map> cycleResp = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap/layout",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "sectionPositions", List.of(),
                        "edges", List.of(
                                Map.of("sourceSectionId", s0, "targetSectionId", s1),
                                Map.of("sourceSectionId", s1, "targetSectionId", s2),
                                Map.of("sourceSectionId", s2, "targetSectionId", s0)
                        )
                ), profHeaders),
                Map.class
        );
        assertThat(cycleResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(cycleResp.getBody().get("error")).isEqualTo("ROADMAP_CYCLE_DETECTED");

        // 2. DAG valido persistido en curso ACTIVE
        ResponseEntity<Map> validLayout = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap/layout",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "sectionPositions", List.of(Map.of("sectionId", s1, "posX", 340, "posY", 120)),
                        "edges", List.of(
                                Map.of("sourceSectionId", s0, "targetSectionId", s1),
                                Map.of("sourceSectionId", s1, "targetSectionId", s2)
                        )
                ), profHeaders),
                Map.class
        );
        assertThat(validLayout.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) validLayout.getBody().get("edges")).hasSize(2);

        // 3. Regla BADGE en s1 y DATE futura en s2
        restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + s1,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "title", "Unidad Badge",
                        "description", "Requiere insignia",
                        "unlockXpThreshold", 0,
                        "unlockRuleType", "BADGE",
                        "unlockBadgeCode", "ONBOARDING_PIONEER"
                ), profHeaders),
                Map.class
        );
        restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap/sections/" + s2,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "title", "Unidad Fecha",
                        "description", "Bloqueada por fecha",
                        "unlockXpThreshold", 0,
                        "unlockRuleType", "DATE",
                        "unlockDate", Instant.now().plus(7, ChronoUnit.DAYS).toString()
                ), profHeaders),
                Map.class
        );

        // Alumno inicialmente tiene s1 y s2 bloqueadas
        ResponseEntity<Map> stuBefore = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap", HttpMethod.GET, new HttpEntity<>(stuHeaders), Map.class);
        List<Map<String, Object>> stuSecsBefore = (List<Map<String, Object>>) stuBefore.getBody().get("sections");
        assertThat(stuSecsBefore.get(1).get("unlocked")).isEqualTo(false);
        assertThat(stuSecsBefore.get(2).get("unlocked")).isEqualTo(false);

        // Sincronizar badge.awarded -> s1 se desbloquea! s2 sigue bloqueada por fecha
        badgeAwardedHandler.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "badge.awarded", "1.0", Instant.now(), "corr", "ms-gamification",
                Map.of("course_id", courseId.toString(), "user_id", studentId.toString(), "badge_code", "ONBOARDING_PIONEER")
        ));
        ResponseEntity<Map> stuAfter = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap", HttpMethod.GET, new HttpEntity<>(stuHeaders), Map.class);
        List<Map<String, Object>> stuSecsAfter = (List<Map<String, Object>>) stuAfter.getBody().get("sections");
        assertThat(stuSecsAfter.get(1).get("unlocked")).isEqualTo(true);
        assertThat(stuSecsAfter.get(2).get("unlocked")).isEqualTo(false);

        // 4. Asistencia de buenas practicas
        ResponseEntity<List> tips = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/roadmap/best-practices",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                List.class
        );
        assertThat(tips.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tips.getBody()).isNotEmpty();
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
