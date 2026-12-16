package com.codepath.engagement;

import com.codepath.engagement.domain.model.EmailDeliveryLogEntity;
import com.codepath.engagement.domain.repository.EmailDeliveryLogRepository;
import com.codepath.engagement.domain.service.EngagementProjectionService;
import com.codepath.engagement.messaging.EventEnvelope;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.SimpleMailMessage;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class NotificationAndSseIntegrationTest extends AbstractEngagementIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EngagementProjectionService projectionService;

    @Autowired
    private EmailDeliveryLogRepository emailDeliveryLogRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void resetMailMock() {
        reset(javaMailSender);
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesSmtpAllowlistTemplatesSseHeadersAndReadFlow() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID profId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID activationUserId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();

        // 1. Proyectar ADMIN, PROFESOR y curso base
        projectionService.handleEvent(envelope("user.registered", Map.of(
                "user_id", adminId.toString(),
                "username", "admin.f43",
                "email", "admin.f43@codepath.edu.ar",
                "role", "ADMIN",
                "registered_at", Instant.now().toString()
        )));
        projectionService.handleEvent(envelope("user.registered", Map.of(
                "user_id", profId.toString(),
                "username", "prof.f43",
                "email", "prof.f43@codepath.edu.ar",
                "role", "PROFESOR",
                "registered_at", Instant.now().toString()
        )));
        projectionService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Algoritmos F4.3",
                "status", "ACTIVE"
        )));

        // 2. Politica SMTP estricta: 4 eventos permitidos
        UUID activationEventId = UUID.randomUUID();
        String secretActivationTokenUrl = "http://localhost:4200/activate?token=secret-tok-999";
        projectionService.handleEvent(new EventEnvelope(
                activationEventId,
                "user.activation.requested",
                "1.0",
                Instant.now(),
                "cid-act-1",
                "ms-iam-config",
                Map.of(
                        "user_id", activationUserId.toString(),
                        "email", "nuevo.f43@codepath.edu.ar",
                        "first_name", "Lucia",
                        "role", "ALUMNO",
                        "activation_url", secretActivationTokenUrl
                )
        ));
        projectionService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "legajo", "88001",
                "email", "alu.f43@codepath.edu.ar"
        )));
        projectionService.handleEvent(envelope("course.enrollment.pending", Map.of(
                "course_id", courseId.toString(),
                "user_id", UUID.randomUUID().toString(),
                "professor_id", profId.toString(),
                "legajo", "88002",
                "email", "pend.f43@codepath.edu.ar"
        )));
        projectionService.handleEvent(envelope("course.enrollment.exception_granted", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "granted_by", profId.toString(),
                "reason", "Equivalencia aprobada",
                "legajo", "88001",
                "email", "alu.f43@codepath.edu.ar"
        )));

        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender, times(4)).send(mailCaptor.capture());
        List<SimpleMailMessage> sentMails = mailCaptor.getAllValues();
        assertThat(sentMails.get(0).getTo()).containsExactly("nuevo.f43@codepath.edu.ar");
        assertThat(sentMails.get(0).getText()).contains("Hola Lucia,").contains(secretActivationTokenUrl);
        assertThat(sentMails.get(1).getTo()).containsExactly("alu.f43@codepath.edu.ar");
        assertThat(sentMails.get(2).getTo()).containsExactly("prof.f43@codepath.edu.ar");
        assertThat(sentMails.get(3).getTo()).containsExactly("alu.f43@codepath.edu.ar");

        // Verificar que email_delivery_logs no almacene tokens/URLs de activacion
        List<EmailDeliveryLogEntity> deliveryLogs = emailDeliveryLogRepository.findAll();
        assertThat(deliveryLogs).anyMatch(l ->
                l.getEventId().equals(activationEventId)
                        && "SENT".equals(l.getStatus())
                        && !l.getSubject().contains("secret-tok-999"));

        // 3. Eventos exclusivamente in-app: CERO emails SMTP
        reset(javaMailSender);

        // Personalizacion de plantilla por curso (ALUMNO 403, PROFESOR titular 200)
        ResponseEntity<Map> forbiddenTemplates = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/notification-templates",
                HttpMethod.GET,
                new HttpEntity<>(headersFor(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(forbiddenTemplates.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Map> customChallengeTpl = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/notification-templates/challenge.published",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "titleTemplate", "[CUSTOM] {{challengeTitle}}",
                        "bodyTemplate", "Curso {{courseTitle}}: {{customMessage}}",
                        "enabled", true
                ), headersFor(profId, "PROFESOR")),
                Map.class
        );
        assertThat(customChallengeTpl.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(customChallengeTpl.getBody().get("customized")).isEqualTo(true);

        projectionService.handleEvent(envelope("challenge.published", Map.of(
                "course_id", courseId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "roadmap_node_id", UUID.randomUUID().toString(),
                "title", "Arboles AVL",
                "mandatory", true,
                "custom_message", "Entrega antes del viernes"
        )));
        projectionService.handleEvent(envelope("ranking.zone.changed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "new_zone", "GOLD"
        )));
        projectionService.handleEvent(envelope("ai.jailbreak.detected", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString()
        )));
        projectionService.handleEvent(envelope("ai.calibration.alert", Map.of(
                "course_id", courseId.toString(),
                "reason", "Divergencia mayor al 15%"
        )));
        projectionService.handleEvent(envelope("course.grades.confirmed", Map.of(
                "course_id", courseId.toString(),
                "total_students", 1,
                "status_counts", Map.of("PROMOCIONADO", 1)
        )));
        projectionService.handleEvent(envelope("course.archived", Map.of(
                "course_id", courseId.toString()
        )));

        // CERO SMTP enviados para cualquiera de los eventos in-app anteriores
        verifyNoInteractions(javaMailSender);

        // Deshabilitar plantilla de ranking y verificar supresion
        restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/notification-templates/ranking.zone.changed",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "titleTemplate", "Ignored",
                        "bodyTemplate", "Ignored",
                        "enabled", false
                ), headersFor(profId, "PROFESOR")),
                Map.class
        );
        ResponseEntity<Map> beforeSuppressed = restTemplate.exchange(
                "/api/v1/engagement/notifications",
                HttpMethod.GET,
                new HttpEntity<>(headersFor(studentId, "ALUMNO")),
                Map.class
        );
        int countBeforeSuppressed = ((Number) beforeSuppressed.getBody().get("unreadCount")).intValue();

        projectionService.handleEvent(envelope("ranking.zone.changed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "new_zone", "BRONZE"
        )));
        verifyNoInteractions(javaMailSender);

        ResponseEntity<Map> studentNotifications = restTemplate.exchange(
                "/api/v1/engagement/notifications",
                HttpMethod.GET,
                new HttpEntity<>(headersFor(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(studentNotifications.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) studentNotifications.getBody().get("unreadCount")).intValue())
                .isEqualTo(countBeforeSuppressed);
        List<Map<String, Object>> items = (List<Map<String, Object>>) studentNotifications.getBody().get("items");
        assertThat(items).anyMatch(item ->
                "challenge.published".equals(item.get("eventType"))
                        && "[CUSTOM] Arboles AVL".equals(item.get("title"))
                        && String.valueOf(item.get("message")).contains("Entrega antes del viernes"));

        // Verificar que admin/profesor recibieron alerta IA
        ResponseEntity<Map> adminNotifications = restTemplate.exchange(
                "/api/v1/engagement/notifications",
                HttpMethod.GET,
                new HttpEntity<>(headersFor(adminId, "ADMIN")),
                Map.class
        );
        List<Map<String, Object>> adminItems = (List<Map<String, Object>>) adminNotifications.getBody().get("items");
        assertThat(adminItems).anyMatch(item ->
                "ai.jailbreak.detected".equals(item.get("eventType"))
                        && "ALERT".equals(item.get("severity")));

        // 4. Ticket SSE efimero en Redis + Stream HTTP headers (no-cache, no-transform, X-Accel-Buffering: no)
        ResponseEntity<Map> ticketResp = restTemplate.exchange(
                "/api/v1/engagement/notifications/stream-ticket",
                HttpMethod.POST,
                new HttpEntity<>(headersFor(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(ticketResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String ticket = String.valueOf(ticketResp.getBody().get("ticket"));
        assertThat(stringRedisTemplate.opsForValue().get("sse:ticket:" + ticket)).contains(studentId.toString());

        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        HttpRequest sseRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/engagement/notifications/stream"))
                .header(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET)
                .header(GatewayAuthFilter.HEADER_USER_ID, studentId.toString())
                .header(GatewayAuthFilter.HEADER_USER_ROLE, "ALUMNO")
                .header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE)
                .GET()
                .build();
        HttpResponse<InputStream> sseResponse = httpClient.send(sseRequest, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream bodyStream = sseResponse.body();
             BufferedReader reader = new BufferedReader(new InputStreamReader(bodyStream, StandardCharsets.UTF_8))) {
            assertThat(sseResponse.statusCode()).isEqualTo(200);
            assertThat(sseResponse.headers().firstValue("Cache-Control").orElse(""))
                    .contains("no-cache")
                    .contains("no-transform");
            assertThat(sseResponse.headers().firstValue("X-Accel-Buffering").orElse(""))
                    .isEqualTo("no");

            StringBuilder firstEvents = new StringBuilder();
            String line;
            int linesRead = 0;
            while ((line = reader.readLine()) != null && linesRead < 6) {
                firstEvents.append(line).append("\n");
                linesRead++;
                if (line.contains("unreadCount")) {
                    break;
                }
            }
            assertThat(firstEvents.toString()).contains("unread-count").contains("unreadCount");
        }

        // 5. Marcar una leida y luego marcar todas leidas
        String firstId = String.valueOf(items.get(0).get("id"));
        ResponseEntity<Map> readOne = restTemplate.exchange(
                "/api/v1/engagement/notifications/" + firstId + "/read",
                HttpMethod.PATCH,
                new HttpEntity<>(headersFor(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(readOne.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readOne.getBody().get("read")).isEqualTo(true);

        ResponseEntity<Map> readAll = restTemplate.exchange(
                "/api/v1/engagement/notifications/read-all",
                HttpMethod.POST,
                new HttpEntity<>(headersFor(studentId, "ALUMNO")),
                Map.class
        );
        assertThat(readAll.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) readAll.getBody().get("unreadCount")).longValue()).isZero();
    }

    private HttpHeaders headersFor(UUID userId, String role) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role);
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, "cid-" + UUID.randomUUID());
        return headers;
    }

    private EventEnvelope envelope(String type, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), type, "1.0", Instant.now(), "cid-f43", "codepath-test", payload);
    }
}
