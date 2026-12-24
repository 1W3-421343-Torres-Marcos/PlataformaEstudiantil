package com.codepath.academic.messaging;

import com.codepath.academic.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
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
    public static final String ROUTING_COURSE_CREATED = "course.created";
    public static final String ROUTING_COURSE_ACTIVATED = "course.activated";
    public static final String ROUTING_COURSE_ARCHIVED = "course.archived";
    public static final String ROUTING_COURSE_SCHEDULE_UPDATED = "course.schedule.updated";
    public static final String ROUTING_ROADMAP_MANDATORY_UPDATED = "course.roadmap.mandatory_updated";
    public static final String ROUTING_CHALLENGE_PUBLISHED = "challenge.published";
    public static final String ROUTING_CHALLENGE_SUBMITTED = "challenge.submitted";
    public static final String ROUTING_CHALLENGE_COMPLETED = "challenge.completed";
    public static final String ROUTING_CHALLENGE_FAILED = "challenge.failed";
    public static final String ROUTING_LIFE_RECOVERY_COMPLETED = "life_recovery.completed";
    public static final String ROUTING_GUIDED_TOUR_COMPLETED = "guided_tour.completed";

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
            String reason,
            String legajo,
            String email
    ) {
        publish(ROUTING_ENROLLMENT_EXCEPTION_GRANTED, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "granted_by", grantedBy.toString(),
                "reason", reason,
                "legajo", legajo != null ? legajo : "",
                "email", email != null ? email : ""
        ));
    }

    public void publishCourseCreated(UUID courseId, UUID professorId, String title, String status) {
        publish(ROUTING_COURSE_CREATED, Map.of(
                "course_id", courseId.toString(),
                "professor_id", professorId.toString(),
                "title", title != null ? title : "",
                "status", status != null ? status : "DRAFT"
        ));
    }

    public void publishRoadmapMandatoryUpdated(UUID courseId, List<UUID> mandatoryChallengeIds) {
        List<String> ids = mandatoryChallengeIds == null
                ? List.of()
                : mandatoryChallengeIds.stream().map(UUID::toString).toList();
        publish(ROUTING_ROADMAP_MANDATORY_UPDATED, Map.of(
                "course_id", courseId.toString(),
                "mandatory_challenge_ids", ids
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

    public void publishCourseScheduleUpdated(UUID courseId, Instant plannedStartDate) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("course_id", courseId.toString());
        if (plannedStartDate != null) {
            payload.put("planned_start_date", plannedStartDate.toString());
        }
        publish(ROUTING_COURSE_SCHEDULE_UPDATED, payload);
    }

    public void publishChallengeSubmitted(
            UUID submissionId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String category,
            int attemptNumber
    ) {
        publishChallengeSubmitted(
                submissionId,
                courseId,
                studentUserId,
                challengeId,
                category,
                attemptNumber,
                "PENDING",
                "BASICO",
                false,
                "",
                0
        );
    }

    public void publishChallengeSubmitted(
            UUID submissionId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String category,
            int attemptNumber,
            String status,
            String difficulty,
            boolean practiceMode,
            String challengeSubtype,
            int maxRetries
    ) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("submission_id", submissionId.toString());
        payload.put("course_id", courseId.toString());
        payload.put("user_id", studentUserId.toString());
        payload.put("challenge_id", challengeId.toString());
        payload.put("category", category);
        payload.put("attempt_number", attemptNumber);
        payload.put("status", status != null ? status : "PENDING");
        payload.put("difficulty", difficulty != null ? difficulty : "BASICO");
        payload.put("practice_mode", practiceMode);
        payload.put("challenge_subtype", challengeSubtype != null ? challengeSubtype : "");
        payload.put("max_retries", maxRetries);
        publish(ROUTING_CHALLENGE_SUBMITTED, payload);
    }

    public void publishChallengeCompleted(
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String difficulty,
            boolean mandatory,
            int attemptNumber,
            int maxRetries
    ) {
        publishChallengeCompleted(
                null,
                courseId,
                studentUserId,
                challengeId,
                difficulty,
                mandatory,
                attemptNumber,
                maxRetries
        );
    }

    public void publishChallengeCompleted(
            UUID submissionId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String difficulty,
            boolean mandatory,
            int attemptNumber,
            int maxRetries
    ) {
        publishChallengeCompleted(
                submissionId, courseId, studentUserId, challengeId, difficulty, mandatory, false, attemptNumber, maxRetries
        );
    }

    public void publishChallengeCompleted(
            UUID submissionId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String difficulty,
            boolean mandatory,
            boolean isLlmGenerated,
            int attemptNumber,
            int maxRetries
    ) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        if (submissionId != null) {
            payload.put("submission_id", submissionId.toString());
        }
        payload.put("course_id", courseId.toString());
        payload.put("user_id", studentUserId.toString());
        payload.put("challenge_id", challengeId.toString());
        payload.put("difficulty", difficulty);
        payload.put("mandatory", mandatory);
        payload.put("is_llm_generated", isLlmGenerated);
        payload.put("attempt_number", attemptNumber);
        payload.put("max_retries", maxRetries);
        publish(ROUTING_CHALLENGE_COMPLETED, payload);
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

    public void publishLifeRecoveryCompleted(
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            int attemptNumber
    ) {
        publish(ROUTING_LIFE_RECOVERY_COMPLETED, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "challenge_id", challengeId.toString(),
                "attempt_number", attemptNumber
        ));
    }

    public void publishChallengePublished(
            UUID courseId,
            UUID challengeId,
            UUID roadmapNodeId,
            String title,
            boolean mandatory,
            String customMessage
    ) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("course_id", courseId.toString());
        payload.put("challenge_id", challengeId.toString());
        if (roadmapNodeId != null) {
            payload.put("roadmap_node_id", roadmapNodeId.toString());
        }
        payload.put("title", title != null ? title : "");
        payload.put("mandatory", mandatory);
        if (customMessage != null && !customMessage.isBlank()) {
            payload.put("custom_message", customMessage.trim());
        }
        publish(ROUTING_CHALLENGE_PUBLISHED, payload);
    }

    public void publishGuidedTourCompleted(
            UUID rewardEventId,
            UUID courseId,
            UUID studentUserId,
            int rewardXp,
            int rewardCoins,
            String badgeCode
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("course_id", courseId.toString());
        payload.put("user_id", studentUserId.toString());
        payload.put("reward_xp", rewardXp);
        payload.put("reward_coins", rewardCoins);
        payload.put("badge_code", badgeCode != null ? badgeCode : "ONBOARDING_PIONEER");
        EventEnvelope envelope = new EventEnvelope(
                rewardEventId,
                ROUTING_GUIDED_TOUR_COMPLETED,
                "1.0",
                Instant.now(),
                correlationId != null ? correlationId : rewardEventId.toString(),
                "ms-academic",
                payload
        );
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_GUIDED_TOUR_COMPLETED, envelope);
        log.info("Evento academico publicado routingKey={} eventId={} courseId={} userId={}",
                ROUTING_GUIDED_TOUR_COMPLETED, envelope.event_id(), courseId, studentUserId);
    }

    private void publish(String routingKey, Map<String, Object> payload) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(routingKey, correlationId, payload);
        rabbitTemplate.convertAndSend(eventsExchange, routingKey, envelope);
        log.info("Evento academico publicado routingKey={} eventId={}", routingKey, envelope.event_id());
    }
}
