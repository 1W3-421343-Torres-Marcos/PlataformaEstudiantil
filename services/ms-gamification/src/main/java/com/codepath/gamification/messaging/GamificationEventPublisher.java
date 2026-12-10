package com.codepath.gamification.messaging;

import com.codepath.gamification.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
public class GamificationEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(GamificationEventPublisher.class);

    public static final String ROUTING_WALLET_XP_UPDATED = "wallet.xp.updated";

    private final RabbitTemplate rabbitTemplate;
    private final String eventsExchange;

    public GamificationEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.events-exchange:codepath.events}") String eventsExchange
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.eventsExchange = eventsExchange;
    }

    public void publishWalletXpUpdated(
            UUID courseId,
            UUID studentUserId,
            int totalXp,
            int availableCoins,
            long walletVersion
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_WALLET_XP_UPDATED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "total_xp", totalXp,
                "available_coins", availableCoins,
                "wallet_version", walletVersion
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_WALLET_XP_UPDATED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} userId={}",
                ROUTING_WALLET_XP_UPDATED, envelope.event_id(), courseId, studentUserId);
    }
}
