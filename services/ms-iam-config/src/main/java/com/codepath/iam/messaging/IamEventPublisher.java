package com.codepath.iam.messaging;

import com.codepath.iam.security.GatewayAuthFilter;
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
 * Publica eventos de dominio e incidentes de seguridad hacia codepath.events (RabbitMQ).
 */
@Component
public class IamEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(IamEventPublisher.class);
    public static final String ROUTING_ADMIN_SECURITY_ALERT = "admin.security.alert";
    public static final String ROUTING_USER_ACTIVATION_REQUESTED = "user.activation.requested";
    public static final String ROUTING_USER_ACTIVATED = "user.activated";
    public static final String ROUTING_USER_REGISTERED = "user.registered";
    public static final String ROUTING_CONFIG_PARAMETER_UPDATED = "config.parameter.updated";
    public static final String ROUTING_RETENTION_WARNING_DUE = "retention.warning.due";
    public static final String ROUTING_RETENTION_ANONYMIZATION_EXECUTED = "retention.anonymization.executed";

    private final RabbitTemplate rabbitTemplate;
    private final String eventsExchange;

    public IamEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.events-exchange:codepath.events}") String eventsExchange
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.eventsExchange = eventsExchange;
    }

    public void publishAdminSecurityAlert(String alertType, UUID targetUserId, String targetUsername, String reason) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(
                ROUTING_ADMIN_SECURITY_ALERT,
                correlationId,
                Map.of(
                        "alert_type", alertType,
                        "target_user_id", targetUserId != null ? targetUserId.toString() : "",
                        "target_username", targetUsername != null ? targetUsername : "",
                        "reason", reason != null ? reason : "",
                        "detected_at", Instant.now().toString()
                )
        );
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_ADMIN_SECURITY_ALERT, envelope);
        log.warn("Alerta de seguridad publicada eventId={} alertType={} targetUsername={}",
                envelope.event_id(), alertType, targetUsername);
    }

    public void publishUserActivationRequested(UUID userId, String email, String role, String activationUrl) {
        publishUserActivationRequested(userId, email, null, role, activationUrl);
    }

    public void publishUserActivationRequested(
            UUID userId,
            String email,
            String firstName,
            String role,
            String activationUrl
    ) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("user_id", userId.toString());
        payload.put("email", email);
        if (firstName != null && !firstName.isBlank()) {
            payload.put("first_name", firstName);
        }
        payload.put("role", role);
        payload.put("activation_url", activationUrl);
        publishUserEvent(ROUTING_USER_ACTIVATION_REQUESTED, payload);
    }

    public void publishUserActivated(UUID userId, String username, String email, String role, String legajo) {
        publishUserEvent(ROUTING_USER_ACTIVATED, Map.of(
                "user_id", userId.toString(),
                "username", username,
                "email", email,
                "role", role,
                "legajo", legajo != null ? legajo : ""
        ));
    }

    public void publishUserRegistered(UUID userId, String username, String email, String role, String legajo) {
        publishUserEvent(ROUTING_USER_REGISTERED, Map.of(
                "user_id", userId.toString(),
                "username", username,
                "email", email,
                "role", role,
                "legajo", legajo != null ? legajo : "",
                "registered_at", Instant.now().toString()
        ));
    }

    public void publishConfigParameterUpdated(
            String parameterCode,
            String newValueJson,
            UUID updatedBy,
            Instant effectiveFrom
    ) {
        publishUserEvent(ROUTING_CONFIG_PARAMETER_UPDATED, Map.of(
                "parameter_code", parameterCode,
                "new_value", newValueJson,
                "updated_by", updatedBy.toString(),
                "effective_from", effectiveFrom.toString()
        ));
    }

    public void publishRetentionWarningDue(UUID courseId, Instant expiresAt, int warningDays) {
        publishUserEvent(ROUTING_RETENTION_WARNING_DUE, Map.of(
                "course_id", courseId.toString(),
                "expires_at", expiresAt.toString(),
                "warning_days", warningDays
        ));
    }

    public void publishRetentionAnonymizationExecuted(UUID courseId, UUID decidedBy, String reason, String anonTag) {
        publishUserEvent(ROUTING_RETENTION_ANONYMIZATION_EXECUTED, Map.of(
                "course_id", courseId.toString(),
                "decided_by", decidedBy.toString(),
                "reason", reason != null ? reason : "PAR-16 retention decision",
                "anon_tag", anonTag,
                "executed_at", Instant.now().toString()
        ));
    }

    private void publishUserEvent(String routingKey, Map<String, Object> payload) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(routingKey, correlationId, payload);
        rabbitTemplate.convertAndSend(eventsExchange, routingKey, envelope);
        log.info("Evento IAM publicado routingKey={} eventId={}", routingKey, envelope.event_id());
    }
}
