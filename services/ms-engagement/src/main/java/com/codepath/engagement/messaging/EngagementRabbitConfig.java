package com.codepath.engagement.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topologia RabbitMQ durable para ms-engagement, incluyendo factory nativa de consumer batching
 * para ingestión anonima desordenada hacia db_surveys_anon (RF-ENC-12).
 */
@Configuration
public class EngagementRabbitConfig {

    public static final String QUEUE_ENGAGEMENT_EVENTS = "engagement.events.queue";
    public static final String QUEUE_ENGAGEMENT_DLQ = "engagement.events.dlq";
    public static final String QUEUE_SURVEY_ANON_INGEST = "engagement.survey.anon.queue";
    public static final String QUEUE_SURVEY_ANON_DLQ = "engagement.survey.anon.dlq";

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
    Queue engagementEventsQueue() {
        return QueueBuilder.durable(QUEUE_ENGAGEMENT_EVENTS)
                .withArgument("x-dead-letter-exchange", "codepath.dlx")
                .withArgument("x-dead-letter-routing-key", QUEUE_ENGAGEMENT_DLQ)
                .build();
    }

    @Bean
    Queue engagementEventsDlq() {
        return QueueBuilder.durable(QUEUE_ENGAGEMENT_DLQ).build();
    }

    @Bean
    Queue surveyAnonIngestQueue() {
        return QueueBuilder.durable(QUEUE_SURVEY_ANON_INGEST)
                .withArgument("x-dead-letter-exchange", "codepath.dlx")
                .withArgument("x-dead-letter-routing-key", QUEUE_SURVEY_ANON_DLQ)
                .build();
    }

    @Bean
    Queue surveyAnonIngestDlq() {
        return QueueBuilder.durable(QUEUE_SURVEY_ANON_DLQ).build();
    }

    @Bean
    Binding bindEngagementConfigUpdated(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("config.parameter.updated");
    }

    @Bean
    Binding bindEngagementUserEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("user.#");
    }

    @Bean
    Binding bindEngagementCourseEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("course.#");
    }

    @Bean
    Binding bindEngagementChallengeEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("challenge.#");
    }

    @Bean
    Binding bindEngagementWalletEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("wallet.#");
    }

    @Bean
    Binding bindEngagementLifeRecoveryEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("life_recovery.#");
    }

    @Bean
    Binding bindEngagementRankingEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("ranking.#");
    }

    @Bean
    Binding bindEngagementAiEvents(Queue engagementEventsQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(engagementEventsQueue).to(codepathEventsExchange).with("ai.#");
    }

    @Bean
    Binding bindEngagementDlq(Queue engagementEventsDlq, TopicExchange codepathDlxExchange) {
        return BindingBuilder.bind(engagementEventsDlq).to(codepathDlxExchange).with(QUEUE_ENGAGEMENT_DLQ);
    }

    @Bean
    Binding bindSurveyAnonIngest(Queue surveyAnonIngestQueue, TopicExchange codepathEventsExchange) {
        return BindingBuilder.bind(surveyAnonIngestQueue).to(codepathEventsExchange)
                .with(EngagementEventPublisher.ROUTING_SURVEY_ANON_INGEST);
    }

    @Bean
    Binding bindSurveyAnonDlq(Queue surveyAnonIngestDlq, TopicExchange codepathDlxExchange) {
        return BindingBuilder.bind(surveyAnonIngestDlq).to(codepathDlxExchange).with(QUEUE_SURVEY_ANON_DLQ);
    }

    @Bean(name = "anonSurveyBatchContainerFactory")
    public SimpleRabbitListenerContainerFactory anonSurveyBatchContainerFactory(
            ConnectionFactory connectionFactory,
            @Value("${app.surveys.anon-batch-size:5}") int batchSize,
            @Value("${app.surveys.anon-receive-timeout-ms:2000}") long receiveTimeoutMs
    ) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setBatchListener(true);
        factory.setConsumerBatchEnabled(true);
        factory.setBatchSize(Math.max(1, batchSize));
        factory.setReceiveTimeout(Math.max(100L, receiveTimeoutMs));
        factory.setDefaultRequeueRejected(false);
        return factory;
    }
}
