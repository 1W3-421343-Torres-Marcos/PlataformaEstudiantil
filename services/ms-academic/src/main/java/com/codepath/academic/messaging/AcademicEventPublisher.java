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
    public static final String ROUTING_CHALLENGE_SUBMITTED = "challenge.submitted";
    public static final String ROUTING_CHALLENGE_COMPLETED = "challenge.completed";
    public static final String ROUTING_CHALLENGE_FAILED = "challenge.failed";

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

    public void publishChallengeSubmitted(
            UUID submissionId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String category,
            int attemptNumber
    ) {
        publish(ROUTING_CHALLENGE_SUBMITTED, Map.of(
                "submission_id", submissionId.toString(),
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "challenge_id", challengeId.toString(),
                "category", category,
                "attempt_number", attemptNumber
        ));
    }

    public void publishChallengeCompleted(
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String difficulty,
            boolean mandatory,
            int attemptNumber
    ) {
        publish(ROUTING_CHALLENGE_COMPLETED, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "challenge_id", challengeId.toString(),
                "difficulty", difficulty,
                "mandatory", mandatory,
                "is_llm_generated", false,
                "attempt_number", attemptNumber
        ));
    }

    public void publishChallengeFailed(
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            int attemptNumber,
            int maxRetries,
            boolean lifeLost
    ) {
        publish(ROUTING_CHALLENGE_FAILED, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "challenge_id", challengeId.toString(),
                "attempt_number", attemptNumber,
                "max_retries", maxRetries,
                "life_lost", lifeLost
        ));
    }

    private void publish(String routingKey, Map<String, Object> payload) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(routingKey, correlationId, payload);
        rabbitTemplate.convertAndSend(eventsExchange, routingKey, envelope);
        log.info("Evento academico publicado routingKey={} eventId={}", routingKey, envelope.event_id());
    }
}
