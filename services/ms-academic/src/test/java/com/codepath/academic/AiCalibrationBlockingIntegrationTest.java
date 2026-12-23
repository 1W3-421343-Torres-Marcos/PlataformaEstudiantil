package com.codepath.academic;

import com.codepath.academic.messaging.AiCalibrationApprovedHandler;
import com.codepath.academic.messaging.EventEnvelope;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba sin el perfil dev-f2-no-ai: ejercita RestAiCalibrationGateway real contra un endpoint HTTP ms-ai.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.rabbitmq.listener.simple.auto-startup=false"
        }
)
@Testcontainers
class AiCalibrationBlockingIntegrationTest {

    private static final String GATEWAY_SECRET = "test-internal-secret";
    private static final AtomicBoolean CALIBRATION_APPROVED = new AtomicBoolean(false);
    private static final AtomicBoolean PENDING_DEFERRED = new AtomicBoolean(false);
    private static final AtomicBoolean GRADES_CONFIRMED = new AtomicBoolean(false);
    private static final AtomicInteger HTTP_STATUS_CODE = new AtomicInteger(200);
    private static HttpServer mockMsAiServer;

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("db_academic")
            .withUsername("academic_user")
            .withPassword("academic_pass");

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @MockBean
    RabbitTemplate rabbitTemplate;

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) throws IOException {
        mockMsAiServer = HttpServer.create(new InetSocketAddress(0), 0);
        mockMsAiServer.createContext("/api/v1/ai/internal/courses/", exchange -> {
            int code = HTTP_STATUS_CODE.get();
            String path = exchange.getRequestURI().getPath();
            String json;
            if (path.contains("/deferred-scores/pending")) {
                boolean hasPending = PENDING_DEFERRED.get();
                json = "{\"hasPending\":" + hasPending + ",\"pendingCount\":" + (hasPending ? 1 : 0) + "}";
            } else {
                json = "{\"approved\":" + CALIBRATION_APPROVED.get() + "}";
            }
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        mockMsAiServer.createContext("/api/v1/gamification/internal/courses/", exchange -> {
            byte[] body = ("{\"confirmed\":" + GRADES_CONFIRMED.get() + "}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        mockMsAiServer.start();
        int aiPort = mockMsAiServer.getAddress().getPort();

        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("app.security.gateway-internal-secret", () -> GATEWAY_SECRET);
        registry.add("app.guided-tour.enforce", () -> "false");
        registry.add("app.clients.ms-ai-base-url", () -> "http://localhost:" + aiPort);
        registry.add("app.clients.ms-gamification-base-url", () -> "http://localhost:" + aiPort);
    }

    @AfterAll
    static void stopMockServer() {
        if (mockMsAiServer != null) {
            mockMsAiServer.stop(0);
        }
    }

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    AiCalibrationApprovedHandler calibrationApprovedHandler;

    @Test
    void blocksActivationForBothProfessorAndAdminUntilRealMsAiApprovesCalibration() {
        UUID profId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        HttpHeaders profHeaders = headers(profId, Role.PROFESOR);
        HttpHeaders adminHeaders = headers(adminId, Role.ADMIN);

        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/academic/courses/from-template",
                new HttpEntity<>(Map.of(
                        "templateCode", "ALGORITMOS_BASE",
                        "code", "ALG-REAL-AI",
                        "title", "Curso Calibracion Real"
                ), profHeaders),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID courseId = UUID.fromString((String) created.getBody().get("id"));

        // Cargar padron
        restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/roster",
                new HttpEntity<>(Map.of("legajo", "7001", "email", "alu.cal@codepath.edu.ar"), profHeaders),
                Map.class
        );

        // Actualizar fecha planificada (RF-IA-36b)
        ResponseEntity<Map> scheduled = restTemplate.exchange(
                "/api/v1/academic/courses/" + courseId + "/schedule",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("plannedStartDate", "2026-12-15T12:00:00Z"), profHeaders),
                Map.class
        );
        assertThat(scheduled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(scheduled.getBody().get("plannedStartDate")).isEqualTo("2026-12-15T12:00:00Z");

        // 1. ms-ai responde approved=false -> rechaza 409 incluso a ADMIN
        HTTP_STATUS_CODE.set(200);
        CALIBRATION_APPROVED.set(false);
        ResponseEntity<Map> blockedAdmin = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/activate",
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(blockedAdmin.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blockedAdmin.getBody()).containsEntry("error", "AI_CALIBRATION_REQUIRED");

        // 2. ms-ai falla 500 -> fail-closed rechaza 409 incluso a ADMIN
        HTTP_STATUS_CODE.set(500);
        ResponseEntity<Map> failClosed = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/activate",
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(failClosed.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(failClosed.getBody()).containsEntry("error", "AI_CALIBRATION_REQUIRED");

        // 3. Consumidor idempotente de ai.calibration.approved
        UUID evtId = UUID.randomUUID();
        EventEnvelope calEvt = new EventEnvelope(
                evtId, "ai.calibration.approved", "1.0", Instant.now(), "cid-cal", "ms-ai",
                Map.of("course_id", courseId.toString())
        );
        assertThat(calibrationApprovedHandler.handleEvent(calEvt)).isTrue();
        assertThat(calibrationApprovedHandler.handleEvent(calEvt)).isFalse();

        // 4. ms-ai responde 200 approved=true -> activacion exitosa
        HTTP_STATUS_CODE.set(200);
        CALIBRATION_APPROVED.set(true);
        ResponseEntity<Map> activated = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/activate",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(activated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(activated.getBody()).containsEntry("status", "ACTIVE");

        // 5. Bloqueo de archivo si existen evaluaciones IA diferidas/DLQ pendientes (F3.5 / RF-IA-27)
        PENDING_DEFERRED.set(true);
        GRADES_CONFIRMED.set(true);
        ResponseEntity<Map> archiveBlocked = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/archive",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(archiveBlocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(archiveBlocked.getBody()).containsEntry("error", "PENDING_DEFERRED_AI_SCORES");

        // 6. Una vez reprocesadas las evaluaciones pendientes y confirmadas las notas -> archiva en 200
        PENDING_DEFERRED.set(false);
        GRADES_CONFIRMED.set(true);
        ResponseEntity<Map> archived = restTemplate.postForEntity(
                "/api/v1/academic/courses/" + courseId + "/archive",
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(archived.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(archived.getBody()).containsEntry("status", "ARCHIVED");
    }

    private HttpHeaders headers(UUID userId, Role role) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return headers;
    }
}
