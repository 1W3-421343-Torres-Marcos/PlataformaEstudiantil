package com.codepath.academic.messaging;

import com.codepath.academic.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Publica eventos de dominio de ms-academic en codepath.events (RabbitMQ).
 */
@Component
public class AcademicEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AcademicEventPublisher.class);

    public static final String ROUTING_ENROLLMENT_VALIDATED = "course.enrollment.validated";
    public static final String ROUTING_ENROLLMENT_PENDING = "course.enrollment.pending";
    public static final String ROUTING_ENROLLMENT_EXCEPTION_GRANTED = "course.enrollment.exception_granted";
    public static final String ROUTING_COURSE_ACTIVATED = "course.activated";
    public static final String ROUTING_COURSE_ARCHIVED = "course.archived";

    private final RabbitTemplate rabbitTemplate;
    private final String eventsExchange;

    public AcademicEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.events-exchange:codepath.events}") String eventsExchange
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.eventsExchange = eventsExchange;
    }

    public void publishEnrollmentValidated(UUID courseId, UUID studentUserId, String legajo, String email) {
        publish(ROUTING_ENROLLMENT_VALIDATED, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "legajo", legajo,
                "email", email
        ));
    }

    public void publishEnrollmentPending(UUID courseId, UUID studentUserId, UUID professorId, String legajo, String email) {
        publish(ROUTING_ENROLLMENT_PENDING, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "professor_id", professorId.toString(),
                "legajo", legajo,
                "email", email
        ));
    }

    public void publishEnrollmentExceptionGranted(
            UUID courseId,
            UUID studentUserId,
            UUID grantedBy,
            String reason
    ) {
        publish(ROUTING_ENROLLMENT_EXCEPTION_GRANTED, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "granted_by", grantedBy.toString(),
                "reason", reason
        ));
    }

    public void publishCourseActivated(UUID courseId, UUID actorUserId) {
        publish(ROUTING_COURSE_ACTIVATED, Map.of(
                "course_id", courseId.toString(),
                "activated_by", actorUserId.toString()
        ));
    }

    public void publishCourseArchived(UUID courseId, Instant archivedAt) {
        publish(ROUTING_COURSE_ARCHIVED, Map.of(
                "course_id", courseId.toString(),
                "archived_at", archivedAt.toString()
        ));
    }

    private void publish(String routingKey, Map<String, Object> payload) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(routingKey, correlationId, payload);
        rabbitTemplate.convertAndSend(eventsExchange, routingKey, envelope);
        log.info("Evento academico publicado routingKey={} eventId={}", routingKey, envelope.event_id());
    }
}
