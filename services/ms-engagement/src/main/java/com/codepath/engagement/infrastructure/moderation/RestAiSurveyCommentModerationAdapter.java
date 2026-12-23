package com.codepath.engagement.infrastructure.moderation;

import com.codepath.engagement.domain.port.SurveyCommentModerationPort;
import com.codepath.engagement.domain.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Adaptador sincrono de moderacion para comentarios extremos 1* / 5* (RF-ENC-07).
 * Nunca envia identificadores de usuario ni curso a ms-ai.
 */
@Component
@Primary
@ConditionalOnProperty(name = "app.moderation.enabled", havingValue = "true", matchIfMissing = true)
public class RestAiSurveyCommentModerationAdapter implements SurveyCommentModerationPort {

    private final AiModerationClient moderationClient;

    public RestAiSurveyCommentModerationAdapter(AiModerationClient moderationClient) {
        this.moderationClient = moderationClient;
    }

    @Override
    public void validateExtremeComment(String surveyKind, String commentText) {
        AiModerationClient.ModerationResult result = moderationClient.moderate("SURVEY_COMMENT", commentText, null);
        if (!result.allowed()) {
            throw DomainException.unprocessableEntity(
                    "SURVEY_COMMENT_MODERATION_BLOCKED",
                    "Tu comentario no cumple las normas de convivencia o respeto. Reescribilo para enviarlo."
            );
        }
    }
}
