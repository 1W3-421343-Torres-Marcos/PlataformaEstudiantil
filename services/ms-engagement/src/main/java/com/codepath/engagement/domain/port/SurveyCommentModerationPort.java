package com.codepath.engagement.domain.port;

/**
 * Puerto hexagonal para moderacion sincrona de comentarios extremos (1* / 5*) en F5.4 (RF-ENC-07).
 */
public interface SurveyCommentModerationPort {

    void validateExtremeComment(String surveyKind, String commentText);
}
