package com.codepath.engagement;

import com.codepath.engagement.domain.repository.ChatPurgeAuditRepository;
import com.codepath.engagement.domain.repository.ChatPurgeTombstoneRepository;
import com.codepath.engagement.domain.service.ChatPurgeService;
import com.codepath.engagement.domain.service.EngagementProjectionService;
import com.codepath.engagement.infrastructure.chat.ChatMessageDocument;
import com.codepath.engagement.messaging.EventEnvelope;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChatWebSocketAndPurgeIntegrationTest extends AbstractEngagementIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EngagementProjectionService projectionService;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private ChatPurgeTombstoneRepository tombstoneRepository;

    @Autowired
    private ChatPurgeAuditRepository purgeAuditRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void setUp() {
        resetMockModeration();
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesNoAttachmentsModerationAppealReportQueueAndPhysicalSocialPurge() {
        UUID courseId = UUID.randomUUID();
        UUID profId = UUID.randomUUID();
        UUID studentA = UUID.randomUUID();
        UUID studentB = UUID.randomUUID();

        projectionService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Chat Interno F5.6",
                "status", "ACTIVE"
        )));

        // 1. WS ticket efimero guardado en Redis
        ResponseEntity<Map> ticketResp = restTemplate.exchange(
                "/api/v1/engagement/chat/ws-ticket",
                HttpMethod.POST,
                new HttpEntity<>(headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(ticketResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String ticket = (String) ticketResp.getBody().get("ticket");
        assertThat(redisTemplate.opsForValue().get("ws:ticket:" + ticket)).contains(studentA.toString());

        // 2. Canales grupales (GROUP_ACADEMIC -> chat_academic, GROUP_SOCIAL -> chat_social)
        ResponseEntity<List> channelsResp = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/chat/channels",
                HttpMethod.GET,
                new HttpEntity<>(headers(studentA, "ALUMNO")),
                List.class
        );
        assertThat(channelsResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> channels = channelsResp.getBody();
        String academicChannelId = (String) channels.stream()
                .filter(c -> "GROUP_ACADEMIC".equals(c.get("channelType"))).findFirst().orElseThrow().get("id");
        String socialChannelId = (String) channels.stream()
                .filter(c -> "GROUP_SOCIAL".equals(c.get("channelType"))).findFirst().orElseThrow().get("id");

        // 3. Prohibicion estricta de imagenes/adjuntos -> 400 CHAT_ATTACHMENTS_FORBIDDEN
        ResponseEntity<Map> imgResp = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + socialChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "Mira <img src=x onerror=alert(1)>"), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(imgResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(imgResp.getBody()).containsEntry("error", "CHAT_ATTACHMENTS_FORBIDDEN");

        ResponseEntity<Map> attachResp = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + socialChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "Hola", "attachments", List.of("file.pdf")), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(attachResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(attachResp.getBody()).containsEntry("error", "CHAT_ATTACHMENTS_FORBIDDEN");

        // 4. Mensaje academico y mencion @agente conservados en chat_academic
        ResponseEntity<Map> acadMsg = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + academicChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "Consulta academica sobre complejidad O(n log n)."), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(acadMsg.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(acadMsg.getBody()).containsEntry("collectionName", "chat_academic");

        // @agente en chat_social -> 400 AGENT_ONLY_IN_ACADEMIC_CHAT
        ResponseEntity<Map> agentSocial = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + socialChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "@agente como funciona Dijkstra?"), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(agentSocial.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(agentSocial.getBody()).containsEntry("error", "AGENT_ONLY_IN_ACADEMIC_CHAT");

        // @agente en chat_academic -> genera respuesta citada AI_AGENT en chat_academic
        ResponseEntity<Map> agentAcad = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + academicChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "@agente como funciona Dijkstra?"), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(agentAcad.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 5. 6 mensajes sociales secuenciales: seq 1,2,3,4(REPORTADO),5,6
        for (int i = 1; i <= 6; i++) {
            ResponseEntity<Map> msg = restTemplate.exchange(
                    "/api/v1/engagement/chat/channels/" + socialChannelId + "/messages",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("content", "Mensaje social #" + i), headers(studentA, "ALUMNO")),
                    Map.class
            );
            assertThat(msg.getStatusCode()).isEqualTo(HttpStatus.OK);
            if (i == 4) {
                String msg4Id = (String) msg.getBody().get("id");
                ResponseEntity<Map> reportResp = restTemplate.exchange(
                        "/api/v1/engagement/chat/messages/" + msg4Id + "/report",
                        HttpMethod.POST,
                        new HttpEntity<>(Map.of("channelId", socialChannelId, "reason", "Revisar tono"), headers(studentB, "ALUMNO")),
                        Map.class
                );
                assertThat(reportResp.getStatusCode()).isEqualTo(HttpStatus.OK);
            }
        }

        // 6. Mensaje bloqueado por moderacion + apelacion + aprobacion docente
        MOCK_MODERATION_RESPONSE.set(new MockModerationResponse(
                200,
                "{\"allowed\":false,\"severity\":\"MEDIUM\",\"categories\":[\"CONVIVENCIA\"],\"userMessageKey\":\"moderation.blocked.conduct\"}"
        ));
        ResponseEntity<Map> blockedResp = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + academicChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "Mensaje dudoso"), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(blockedResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(blockedResp.getBody())
                .containsEntry("blockedByModeration", true)
                .containsEntry("appealAllowed", true);
        String blockedMsgId = (String) blockedResp.getBody().get("id");

        ResponseEntity<Map> appealResp = restTemplate.exchange(
                "/api/v1/engagement/chat/appeals",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "channelId", academicChannelId,
                        "messageId", blockedMsgId,
                        "reason", "Fue un falso positivo en contexto de broma academica"
                ), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(appealResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String appealId = (String) appealResp.getBody().get("id");

        // Bandeja docente muestra apelacion y reporte con ventana +-1
        ResponseEntity<Map> queueResp = restTemplate.exchange(
                "/api/v1/engagement/courses/" + courseId + "/chat/moderation-queue",
                HttpMethod.GET,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(queueResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> openReports = (List<Map<String, Object>>) queueResp.getBody().get("openReports");
        assertThat(openReports).hasSize(1);
        List<Map<String, Object>> reportContext = (List<Map<String, Object>>) openReports.get(0).get("contextMessages");
        assertThat(reportContext).hasSize(3); // seq 3, 4, 5

        // Resolver apelacion aprobando
        ResponseEntity<Map> resolvedAppeal = restTemplate.exchange(
                "/api/v1/engagement/chat/appeals/" + appealId + "/resolve",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("decision", "APPROVE", "note", "Aprobado por contexto"), headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(resolvedAppeal.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resolvedAppeal.getBody()).containsEntry("status", "APPROVED");

        // 7. Archivar curso -> purga fisica de chat_social (mantiene seq 3,4,5; purga seq 1,2,6)
        // chat_academic queda 100% intacto!
        projectionService.handleEvent(envelope("course.archived", Map.of(
                "course_id", courseId.toString(),
                "archived_at", Instant.now().toString()
        )));

        List<ChatMessageDocument> socialAfter = mongoTemplate.find(
                Query.query(Criteria.where("channelId").is(socialChannelId)),
                ChatMessageDocument.class,
                ChatPurgeService.COLLECTION_SOCIAL
        );
        assertThat(socialAfter).extracting(ChatMessageDocument::getSequenceNumber)
                .containsExactlyInAnyOrder(3L, 4L, 5L);

        List<ChatMessageDocument> academicAfter = mongoTemplate.find(
                Query.query(Criteria.where("channelId").is(academicChannelId)),
                ChatMessageDocument.class,
                ChatPurgeService.COLLECTION_ACADEMIC
        );
        assertThat(academicAfter).hasSize(4); // acadMsg + agentAcad + AI_AGENT reply + blocked/approved msg
        assertThat(academicAfter).anyMatch(d -> "AI_AGENT".equals(d.getSenderRole()) && d.getContent().contains("Guia Grafos"));

        assertThat(tombstoneRepository.findByCourseId(courseId)).hasSize(3);
        assertThat(purgeAuditRepository.findByCourseIdOrderByExecutedAtDesc(courseId)).isNotEmpty();

        // 8. Chat en curso ARCHIVED pasa a solo lectura -> 409 COURSE_ARCHIVED_CHAT_READ_ONLY
        resetMockModeration();
        ResponseEntity<Map> postArchiveMsg = restTemplate.exchange(
                "/api/v1/engagement/chat/channels/" + academicChannelId + "/messages",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("content", "Intentando escribir luego de archivar"), headers(studentA, "ALUMNO")),
                Map.class
        );
        assertThat(postArchiveMsg.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(postArchiveMsg.getBody()).containsEntry("error", "COURSE_ARCHIVED_CHAT_READ_ONLY");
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
