package com.codepath.engagement.infrastructure.moderation;

import com.codepath.engagement.domain.port.SurveyCommentModerationPort;
import org.springframework.stereotype.Component;

/**
 * Adaptador MVP F4: permite persistir comentario extremo tras validar obligatoriedad;
 * en F5.4 se reemplaza por cliente REST sincrono hacia el Moderador IA de ms-ai (RF-ENC-07).
 */
@Component
public class NoOpSurveyCommentModerationAdapter implements SurveyCommentModerationPort {

    @Override
    public void validateExtremeComment(String surveyKind, String commentText) {
        // Sin bloqueo IA hasta F5.4
    }
}
