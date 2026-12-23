package com.codepath.engagement.messaging;

import com.codepath.engagement.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class EngagementEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EngagementEventPublisher.class);

    public static final String ROUTING_SURVEY_COMPLETED = "survey.completed";
    public static final String ROUTING_SURVEY_ANON_INGEST = "survey.anon.ingest";
    public static final String ROUTING_CHAT_MESSAGE_REPORTED = "chat.message.reported";
    public static final String ROUTING_CHAT_SOCIAL_PURGED = "chat.social.purged";
    private static final String ANON_CORRELATION_ID = "ANON-BATCH";

    private final RabbitTemplate rabbitTemplate;
    private final String eventsExchange;

    public EngagementEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.events-exchange:codepath.events}") String eventsExchange
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.eventsExchange = eventsExchange;
    }

    /**
     * Publica cumplimiento del gate CSAT sin revelar si el usuario respondio o declino ni sus puntajes.
     */
    public void publishSurveyCompleted(
            UUID surveyPeriodId,
            String surveyKind,
            String targetScopeId,
            UUID courseId,
            UUID userId
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("survey_period_id", surveyPeriodId.toString());
        payload.put("survey_kind", surveyKind);
        payload.put("target_scope_id", targetScopeId);
        if (courseId != null) {
            payload.put("course_id", courseId.toString());
        }
        payload.put("user_id", userId.toString());
        payload.put("gate_satisfied", true);

        EventEnvelope envelope = EventEnvelope.of(ROUTING_SURVEY_COMPLETED, correlationId, payload);
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_SURVEY_COMPLETED, envelope);
        log.info("Evento survey.completed publicado eventId={} kind={} scope={}",
                envelope.event_id(), surveyKind, targetScopeId);
    }

    /**
     * Encola respuesta estrictamente anonima hacia db_surveys_anon (sin user_id, sin correlationId de usuario, sin timestamp exacto).
     */
    public void publishAnonymousSurveyIngest(
            String surveyKind,
            String targetScopeId,
            String batchWindow,
            int dim1Score,
            int dim2Score,
            int dim3Score,
            String commentText
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("survey_kind", surveyKind);
        payload.put("target_scope_id", targetScopeId);
        payload.put("batch_window", batchWindow);
        payload.put("dim_1_score", dim1Score);
        payload.put("dim_2_score", dim2Score);
        payload.put("dim_3_score", dim3Score);
        if (commentText != null && !commentText.isBlank()) {
            payload.put("comment_text", commentText);
        }

        EventEnvelope envelope = EventEnvelope.of(ROUTING_SURVEY_ANON_INGEST, ANON_CORRELATION_ID, payload);
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_SURVEY_ANON_INGEST, envelope);
        log.info("Respuesta anonima encolada para lote batchWindow={} kind={}", batchWindow, surveyKind);
    }

    public void publishChatMessageReported(
            UUID courseId,
            UUID channelId,
            String messageId,
            UUID reportId,
            UUID reporterUserId
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_CHAT_MESSAGE_REPORTED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "channel_id", channelId.toString(),
                "message_id", messageId,
                "report_id", reportId.toString(),
                "reporter_user_id", reporterUserId.toString()
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_CHAT_MESSAGE_REPORTED, envelope);
        log.info("Evento chat.message.reported publicado eventId={} courseId={} messageId={}",
                envelope.event_id(), courseId, messageId);
    }

    public void publishChatSocialPurged(
            UUID courseId,
            String triggerReason,
            long purgedCount,
            long retainedCount
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_CHAT_SOCIAL_PURGED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "trigger_reason", triggerReason,
                "purged_count", purgedCount,
                "retained_count", retainedCount
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_CHAT_SOCIAL_PURGED, envelope);
        log.info("Evento chat.social.purged publicado eventId={} courseId={} purged={} retained={}",
                envelope.event_id(), courseId, purgedCount, retainedCount);
    }
}
