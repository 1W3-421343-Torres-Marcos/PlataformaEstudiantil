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
}
