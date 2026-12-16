package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "survey_periods")
public class SurveyPeriodEntity {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "survey_kind", nullable = false, length = 32)
    private SurveyKind surveyKind;

    @Column(name = "target_scope_id", nullable = false, length = 64)
    private String targetScopeId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "opens_at", nullable = false)
    private Instant opensAt;

    @Column(name = "closes_at")
    private Instant closesAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SurveyPeriodEntity() {
    }

    public static SurveyPeriodEntity create(
            SurveyKind surveyKind,
            String targetScopeId,
            String title,
            Instant opensAt,
            Instant closesAt,
            Instant now
    ) {
        SurveyPeriodEntity entity = new SurveyPeriodEntity();
        entity.id = UUID.randomUUID();
        entity.surveyKind = surveyKind;
        entity.targetScopeId = targetScopeId.trim();
        entity.title = title.trim();
        entity.active = true;
        entity.opensAt = opensAt != null ? opensAt : now;
        entity.closesAt = closesAt;
        entity.createdAt = now;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public SurveyKind getSurveyKind() {
        return surveyKind;
    }

    public String getTargetScopeId() {
        return targetScopeId;
    }

    public String getTitle() {
        return title;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getOpensAt() {
        return opensAt;
    }

    public Instant getClosesAt() {
        return closesAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
