package com.codepath.gamification.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Envelope estandar de eventos RabbitMQ definido en /docs/contracts/asyncapi/platform-events.yaml.
 */
public record EventEnvelope(
        UUID event_id,
        String event_type,
        String schema_version,
        Instant occurred_at,
        String correlation_id,
        String producer,
        Map<String, Object> payload
) {
    public static EventEnvelope of(String eventType, String correlationId, Map<String, Object> payload) {
        return new EventEnvelope(
                UUID.randomUUID(),
                eventType,
                "1.0",
                Instant.now(),
                correlationId != null ? correlationId : UUID.randomUUID().toString(),
                "ms-gamification",
                payload
        );
    }
}
