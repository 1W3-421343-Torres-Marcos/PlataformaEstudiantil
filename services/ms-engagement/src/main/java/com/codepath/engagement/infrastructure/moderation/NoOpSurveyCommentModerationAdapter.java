package com.codepath.engagement.infrastructure.moderation;

import com.codepath.engagement.domain.port.SurveyCommentModerationPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Adaptador de respaldo desactivado cuando app.moderation.enabled=true (RF-ENC-07).
 */
@Component
@ConditionalOnProperty(name = "app.moderation.enabled", havingValue = "false")
public class NoOpSurveyCommentModerationAdapter implements SurveyCommentModerationPort {

    @Override
    public void validateExtremeComment(String surveyKind, String commentText) {
        // Sin bloqueo IA hasta F5.4
    }
}
