package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Registra UNICAMENTE cumplimiento (COMPLETED | DECLINED) sin puntajes ni comentarios (RF-ENC-12).
 */
@Entity
@Table(name = "survey_completions")
public class SurveyCompletionEntity {

    @Id
    private UUID id;

    @Column(name = "survey_period_id", nullable = false)
    private UUID surveyPeriodId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SurveyCompletionStatus status;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected SurveyCompletionEntity() {
    }

    public static SurveyCompletionEntity create(
            UUID surveyPeriodId,
            UUID userId,
            SurveyCompletionStatus status,
            Instant now
    ) {
        SurveyCompletionEntity entity = new SurveyCompletionEntity();
        entity.id = UUID.randomUUID();
        entity.surveyPeriodId = surveyPeriodId;
        entity.userId = userId;
        entity.status = status;
        entity.recordedAt = now;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSurveyPeriodId() {
        return surveyPeriodId;
    }

    public UUID getUserId() {
        return userId;
    }

    public SurveyCompletionStatus getStatus() {
        return status;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
