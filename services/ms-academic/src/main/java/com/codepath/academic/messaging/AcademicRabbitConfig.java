package com.codepath.academic.messaging;

import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

/**
 * Topologia AMQP durable con DLQ y consumidor real de eventos para ms-academic.
 */
@Configuration
public class AcademicRabbitConfig {

    public static final String QUEUE_ACADEMIC_EVENTS = "academic.events.queue";
    public static final String QUEUE_ACADEMIC_DLQ = "academic.events.dlq";

    @Bean
    TopicExchange codepathEventsExchange(
            @Value("${app.messaging.events-exchange:codepath.events}") String exchangeName
    ) {
        return new TopicExchange(exchangeName, true, false);
    }

    @Bean
    TopicExchange codepathDlxExchange() {
        return new TopicExchange("codepath.dlx", true, false);
    }

    @Bean
    Queue academicEventsQueue() {
        return QueueBuilder.durable(QUEUE_ACADEMIC_EVENTS)
                .withArgument("x-dead-letter-exchange", "codepath.dlx")
                .withArgument("x-dead-letter-routing-key", QUEUE_ACADEMIC_DLQ)
                .build();
    }

    @Bean
    Queue academicEventsDlq() {
        return QueueBuilder.durable(QUEUE_ACADEMIC_DLQ).build();
    }

    @Bean
    Binding bindAcademicConfigParameterUpdated(Queue academicEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(academicEventsQueue).to(codepathEventsExchange).with("config.parameter.updated");
    }

    @Bean
    Binding bindAcademicWalletXpUpdated(Queue academicEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(academicEventsQueue).to(codepathEventsExchange).with("wallet.xp.updated");
    }

    @Bean
    Binding bindAcademicWalletLivesUpdated(Queue academicEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(academicEventsQueue).to(codepathEventsExchange).with("wallet.lives.updated");
    }

    @Bean
    Binding bindAcademicAiCalibrationApproved(Queue academicEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(academicEventsQueue).to(codepathEventsExchange).with("ai.calibration.approved");
    }

    @Bean
    Binding bindAcademicBadgeAwarded(Queue academicEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(academicEventsQueue).to(codepathEventsExchange).with("badge.#");
    }

    @Bean
    Binding bindAcademicDlq(Queue academicEventsDlq, TopicExchange codepathDlxExchange) {
        return BindingBuilder.bind(academicEventsDlq).to(codepathDlxExchange).with(QUEUE_ACADEMIC_DLQ);
    }

    @Component
    public static class AcademicEventsListener {

        private final ConfigParameterUpdatedHandler configHandler;
        private final WalletXpUpdatedHandler walletXpHandler;
        private final WalletLivesUpdatedHandler walletLivesHandler;
        private final AiCalibrationApprovedHandler calibrationApprovedHandler;
        private final BadgeAwardedHandler badgeAwardedHandler;

        public AcademicEventsListener(
                ConfigParameterUpdatedHandler configHandler,
                WalletXpUpdatedHandler walletXpHandler,
                WalletLivesUpdatedHandler walletLivesHandler,
                AiCalibrationApprovedHandler calibrationApprovedHandler,
                BadgeAwardedHandler badgeAwardedHandler
        ) {
            this.configHandler = configHandler;
            this.walletXpHandler = walletXpHandler;
            this.walletLivesHandler = walletLivesHandler;
            this.calibrationApprovedHandler = calibrationApprovedHandler;
            this.badgeAwardedHandler = badgeAwardedHandler;
        }

        @RabbitListener(queues = QUEUE_ACADEMIC_EVENTS)
        public void onMessage(EventEnvelope envelope) {
            if (envelope == null || envelope.event_type() == null) {
                throw new AmqpRejectAndDontRequeueException("Envelope invalido recibido en ms-academic.");
            }
            if (envelope.correlation_id() != null) {
                MDC.put("correlationId", envelope.correlation_id());
            }
            try {
                switch (envelope.event_type()) {
                    case "config.parameter.updated" -> configHandler.handleEvent(envelope);
                    case "wallet.xp.updated" -> walletXpHandler.handleEvent(envelope);
                    case "wallet.lives.updated" -> walletLivesHandler.handleEvent(envelope);
                    case "ai.calibration.approved" -> calibrationApprovedHandler.handleEvent(envelope);
                    case "badge.awarded" -> badgeAwardedHandler.handleEvent(envelope);
                    default -> {
                        // Evento no suscrito por ms-academic
                    }
                }
            } finally {
                MDC.remove("correlationId");
            }
        }
    }
}
