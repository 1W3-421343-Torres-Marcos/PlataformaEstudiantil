package com.codepath.engagement.messaging;

import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository.AnonymousSurveyRow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Worker de ingestion anonima basado en consumer batching nativo de Spring AMQP.
 * Valida item por item (aislando corruptos a DLQ), baraja el lote y ejecuta batchUpdate en db_surveys_anon.
 */
@Component
public class AnonymousSurveyBatchWorker {

    private static final Logger log = LoggerFactory.getLogger(AnonymousSurveyBatchWorker.class);

    private final SurveysAnonRepository surveysAnonRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public AnonymousSurveyBatchWorker(
            SurveysAnonRepository surveysAnonRepository,
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper
    ) {
        this.surveysAnonRepository = surveysAnonRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(
            queues = EngagementRabbitConfig.QUEUE_SURVEY_ANON_INGEST,
            containerFactory = "anonSurveyBatchContainerFactory"
    )
    public void onBatch(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }

        List<AnonymousSurveyRow> validRows = new ArrayList<>(messages.size());
        for (Message msg : messages) {
            try {
                AnonymousSurveyRow row = parseAndValidate(msg);
                validRows.add(row);
            } catch (Exception ex) {
                log.warn("Mensaje anonimo invalido aislado hacia DLQ: {}", ex.getMessage());
                rabbitTemplate.send("codepath.dlx", EngagementRabbitConfig.QUEUE_SURVEY_ANON_DLQ, msg);
            }
        }

        if (validRows.isEmpty()) {
            return;
        }

        Collections.shuffle(validRows);
        surveysAnonRepository.insertBatch(validRows);
        log.info("Lote anonimo CSAT persistido en db_surveys_anon count={}", validRows.size());
    }

    private AnonymousSurveyRow parseAndValidate(Message message) throws Exception {
        JsonNode root = objectMapper.readTree(message.getBody());
        JsonNode payload = root.has("payload") && root.get("payload").isObject() ? root.get("payload") : root;

        String rawKind = payload.path("survey_kind").asText("");
        SurveyKind kind = SurveyKind.parseStrict(rawKind);

        String targetScopeId = payload.path("target_scope_id").asText("").trim();
        String batchWindow = payload.path("batch_window").asText("").trim();
        if (!StringUtils.hasText(targetScopeId) || !StringUtils.hasText(batchWindow)) {
            throw new IllegalArgumentException("target_scope_id y batch_window son obligatorios.");
        }

        int dim1 = readScore(payload, "dim_1_score");
        int dim2 = readScore(payload, "dim_2_score");
        int dim3 = readScore(payload, "dim_3_score");

        String comment = null;
        if (payload.hasNonNull("comment_text")) {
            String trimmed = payload.get("comment_text").asText("").trim();
            if (!trimmed.isEmpty()) {
                comment = trimmed;
            }
        }
        if ((dim1 == 1 || dim1 == 5 || dim2 == 1 || dim2 == 5 || dim3 == 1 || dim3 == 5)
                && !StringUtils.hasText(comment)) {
            throw new IllegalArgumentException("Comentario obligatorio para puntajes extremos 1 o 5.");
        }

        return new AnonymousSurveyRow(
                kind.name(),
                targetScopeId,
                batchWindow,
                dim1,
                dim2,
                dim3,
                comment
        );
    }

    private int readScore(JsonNode payload, String field) {
        if (!payload.has(field) || !payload.get(field).isIntegralNumber()) {
            throw new IllegalArgumentException("Campo entero requerido: " + field);
        }
        int score = payload.get(field).asInt();
        if (score < 1 || score > 5) {
            throw new IllegalArgumentException("Puntaje fuera de rango 1..5 en " + field);
        }
        return score;
    }
}
