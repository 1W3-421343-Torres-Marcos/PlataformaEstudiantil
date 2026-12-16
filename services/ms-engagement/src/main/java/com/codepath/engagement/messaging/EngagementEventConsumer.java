package com.codepath.engagement.messaging;

import com.codepath.engagement.domain.service.EngagementProjectionService;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class EngagementEventConsumer {

    private final EngagementProjectionService projectionService;

    public EngagementEventConsumer(EngagementProjectionService projectionService) {
        this.projectionService = projectionService;
    }

    @RabbitListener(queues = EngagementRabbitConfig.QUEUE_ENGAGEMENT_EVENTS)
    public void onMessage(EventEnvelope envelope) {
        if (envelope == null || envelope.event_type() == null) {
            throw new AmqpRejectAndDontRequeueException("Envelope invalido recibido en ms-engagement.");
        }
        if (envelope.correlation_id() != null) {
            MDC.put("correlationId", envelope.correlation_id());
        }
        try {
            projectionService.handleEvent(envelope);
        } finally {
            MDC.remove("correlationId");
        }
    }
}
