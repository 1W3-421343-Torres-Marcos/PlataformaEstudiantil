package com.codepath.gamification.messaging;

import com.codepath.gamification.domain.service.WalletLedgerService;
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
 * Topologia AMQP durable con DLQ y consumidor idempotente para ms-gamification.
 */
@Configuration
public class GamificationRabbitConfig {

    public static final String QUEUE_GAMIFICATION_EVENTS = "gamification.events.queue";
    public static final String QUEUE_GAMIFICATION_DLQ = "gamification.events.dlq";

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
    Queue gamificationEventsQueue() {
        return QueueBuilder.durable(QUEUE_GAMIFICATION_EVENTS)
                .withArgument("x-dead-letter-exchange", "codepath.dlx")
                .withArgument("x-dead-letter-routing-key", QUEUE_GAMIFICATION_DLQ)
                .build();
    }

    @Bean
    Queue gamificationEventsDlq() {
        return QueueBuilder.durable(QUEUE_GAMIFICATION_DLQ).build();
    }

    @Bean
    Binding bindGamificationConfigUpdated(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("config.parameter.updated");
    }

    @Bean
    Binding bindGamificationCourseLifecycle(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("course.#");
    }

    @Bean
    Binding bindGamificationChallenges(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("challenge.#");
    }

    @Bean
    Binding bindGamificationLifeRecovery(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("life_recovery.#");
    }

    @Bean
    Binding bindGamificationAiEvents(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("ai.#");
    }

    @Bean
    Binding bindGamificationSurveys(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("survey.completed");
    }

    @Bean
    Binding bindGamificationGuidedTour(Queue gamificationEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(gamificationEventsQueue).to(codepathEventsExchange).with("guided_tour.#");
    }

    @Bean
    Binding bindGamificationDlq(Queue gamificationEventsDlq, TopicExchange codepathDlxExchange) {
        return BindingBuilder.bind(gamificationEventsDlq).to(codepathDlxExchange).with(QUEUE_GAMIFICATION_DLQ);
    }

    @Component
    public static class GamificationEventsListener {

        private final WalletLedgerService walletLedgerService;

        public GamificationEventsListener(WalletLedgerService walletLedgerService) {
            this.walletLedgerService = walletLedgerService;
        }

        @RabbitListener(queues = QUEUE_GAMIFICATION_EVENTS)
        public void onMessage(EventEnvelope envelope) {
            if (envelope == null || envelope.event_type() == null) {
                throw new AmqpRejectAndDontRequeueException("Envelope invalido recibido en ms-gamification.");
            }
            if (envelope.correlation_id() != null) {
                MDC.put("correlationId", envelope.correlation_id());
            }
            try {
                walletLedgerService.handleEvent(envelope);
            } finally {
                MDC.remove("correlationId");
            }
        }
    }
}
