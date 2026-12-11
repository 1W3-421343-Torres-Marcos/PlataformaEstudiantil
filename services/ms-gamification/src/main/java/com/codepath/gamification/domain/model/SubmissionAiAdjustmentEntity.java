package com.codepath.gamification.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "submission_ai_adjustments")
public class SubmissionAiAdjustmentEntity {

    @Id
    @Column(name = "submission_id", nullable = false, updatable = false)
    private UUID submissionId;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false)
    private UUID studentUserId;

    @Column(name = "challenge_id")
    private UUID challengeId;

    @Column(name = "base_xp_awarded")
    private Integer baseXpAwarded;

    @Column(name = "base_completed", nullable = false)
    private boolean baseCompleted;

    @Column(name = "pending_modifier_pct")
    private Double pendingModifierPct;

    @Column(name = "pending_eval_event_id")
    private UUID pendingEvalEventId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "pending_metadata_json", columnDefinition = "jsonb")
    private JsonNode pendingMetadataJson;

    @Column(name = "applied_modifier_pct")
    private Double appliedModifierPct;

    @Column(name = "applied_xp_delta", nullable = false)
    private int appliedXpDelta;

    @Column(name = "model_id", length = 128)
    private String modelId;

    @Column(name = "model_version", length = 64)
    private String modelVersion;

    @Column(name = "rubric_version", length = 32)
    private String rubricVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SubmissionAiAdjustmentEntity() {
    }

    public static SubmissionAiAdjustmentEntity create(
            UUID submissionId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            Instant now
    ) {
        SubmissionAiAdjustmentEntity entity = new SubmissionAiAdjustmentEntity();
        entity.submissionId = submissionId;
        entity.courseId = courseId;
        entity.studentUserId = studentUserId;
        entity.challengeId = challengeId;
        entity.baseCompleted = false;
        entity.appliedXpDelta = 0;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    public void markBaseCompleted(UUID challengeId, int baseXpAwarded, Instant now) {
        if (this.challengeId == null && challengeId != null) {
            this.challengeId = challengeId;
        }
        this.baseCompleted = true;
        this.baseXpAwarded = baseXpAwarded;
        this.updatedAt = now;
    }

    public void storePendingEvaluation(
            UUID evalEventId,
            double modifierPct,
            String modelId,
            String modelVersion,
            String rubricVersion,
            JsonNode metadata,
            Instant now
    ) {
        this.pendingEvalEventId = evalEventId;
        this.pendingModifierPct = modifierPct;
        this.modelId = modelId;
        this.modelVersion = modelVersion;
        this.rubricVersion = rubricVersion;
        this.pendingMetadataJson = metadata;
        this.updatedAt = now;
    }

    public void markApplied(
            double modifierPct,
            int xpDelta,
            String modelId,
            String modelVersion,
            String rubricVersion,
            Instant now
    ) {
        this.appliedModifierPct = modifierPct;
        this.appliedXpDelta = xpDelta;
        this.pendingModifierPct = null;
        this.pendingEvalEventId = null;
        this.pendingMetadataJson = null;
        if (modelId != null) {
            this.modelId = modelId;
        }
        if (modelVersion != null) {
            this.modelVersion = modelVersion;
        }
        if (rubricVersion != null) {
            this.rubricVersion = rubricVersion;
        }
        this.updatedAt = now;
    }

    public UUID getSubmissionId() {
        return submissionId;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getStudentUserId() {
        return studentUserId;
    }

    public UUID getChallengeId() {
        return challengeId;
    }

    public Integer getBaseXpAwarded() {
        return baseXpAwarded;
    }

    public boolean isBaseCompleted() {
        return baseCompleted;
    }

    public Double getPendingModifierPct() {
        return pendingModifierPct;
    }

    public UUID getPendingEvalEventId() {
        return pendingEvalEventId;
    }

    public JsonNode getPendingMetadataJson() {
        return pendingMetadataJson;
    }

    public Double getAppliedModifierPct() {
        return appliedModifierPct;
    }

    public int getAppliedXpDelta() {
        return appliedXpDelta;
    }

    public String getModelId() {
        return modelId;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public String getRubricVersion() {
        return rubricVersion;
    }
}
