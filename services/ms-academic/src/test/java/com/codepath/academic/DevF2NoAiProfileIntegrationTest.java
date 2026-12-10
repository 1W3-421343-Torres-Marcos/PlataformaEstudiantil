package com.codepath.academic;

import com.codepath.academic.domain.port.AiCalibrationGateway;
import com.codepath.academic.domain.port.GamificationClosureGateway;
import com.codepath.academic.infrastructure.client.DevF2NoAiCalibrationGateway;
import com.codepath.academic.infrastructure.client.RestGamificationClosureGateway;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("dev-f2-no-ai")
class DevF2NoAiProfileIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private AiCalibrationGateway aiCalibrationGateway;

    @Autowired
    private GamificationClosureGateway gamificationClosureGateway;

    @Test
    void devF2NoAiProfileStubsOnlyAiWhileKeepingGamificationClosureHookReal() {
        assertThat(aiCalibrationGateway).isInstanceOf(DevF2NoAiCalibrationGateway.class);
        assertThat(gamificationClosureGateway).isInstanceOf(RestGamificationClosureGateway.class);

        boolean prevAi = AI_CALIBRATION_APPROVED.get();
        boolean prevDeferred = AI_PENDING_DEFERRED.get();
        boolean prevGrades = GAMIFICATION_GRADES_CONFIRMED.get();
        try {
            // Aunque ms-ai reportara false, DevF2NoAiCalibrationGateway habilita activacion
            AI_CALIBRATION_APPROVED.set(false);
            AI_PENDING_DEFERRED.set(true);
            GAMIFICATION_GRADES_CONFIRMED.set(false);

            UUID profId = UUID.randomUUID();
            HttpHeaders profHeaders = new HttpHeaders();
            profHeaders.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
            profHeaders.set(GatewayAuthFilter.HEADER_USER_ID, profId.toString());
            profHeaders.set(GatewayAuthFilter.HEADER_USER_ROLE, Role.PROFESOR.name());
            profHeaders.set(GatewayAuthFilter.HEADER_USER_EMAIL, "prof.f24@codepath.edu.ar");
            profHeaders.set(GatewayAuthFilter.HEADER_USER_LEGAJO, "PROF-24");

            ResponseEntity<Map> created = restTemplate.postForEntity(
                    "/api/v1/academic/courses/from-template",
                    new HttpEntity<>(Map.of("templateCode", "ALGORITMOS_BASE", "title", "Curso Dev F2.4"), profHeaders),
                    Map.class
            );
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            UUID courseId = UUID.fromString((String) created.getBody().get("id"));

            restTemplate.postForEntity(
                    "/api/v1/academic/courses/" + courseId + "/roster",
                    new HttpEntity<>(Map.of("legajo", "8001", "email", "alu.f24@codepath.edu.ar"), profHeaders),
                    Map.class
            );

            ResponseEntity<Map> activated = restTemplate.postForEntity(
                    "/api/v1/academic/courses/" + courseId + "/activate",
                    new HttpEntity<>(profHeaders),
                    Map.class
            );
            assertThat(activated.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(activated.getBody()).containsEntry("status", "ACTIVE");

            // Archivo debe ser bloqueado por RestGamificationClosureGateway real si confirmed=false
            ResponseEntity<Map> blockedArchive = restTemplate.postForEntity(
                    "/api/v1/academic/courses/" + courseId + "/archive",
                    new HttpEntity<>(profHeaders),
                    Map.class
            );
            assertThat(blockedArchive.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(blockedArchive.getBody()).containsEntry("error", "FINAL_GRADES_NOT_CONFIRMED");

            // Cuando ms-gamification confirma notas -> archivo procede
            GAMIFICATION_GRADES_CONFIRMED.set(true);
            ResponseEntity<Map> archived = restTemplate.postForEntity(
                    "/api/v1/academic/courses/" + courseId + "/archive",
                    new HttpEntity<>(profHeaders),
                    Map.class
            );
            assertThat(archived.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(archived.getBody()).containsEntry("status", "ARCHIVED");
        } finally {
            AI_CALIBRATION_APPROVED.set(prevAi);
            AI_PENDING_DEFERRED.set(prevDeferred);
            GAMIFICATION_GRADES_CONFIRMED.set(prevGrades);
        }
    }
}
