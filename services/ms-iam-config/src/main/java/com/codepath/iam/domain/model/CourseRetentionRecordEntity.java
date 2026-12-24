package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "course_retention_records")
public class CourseRetentionRecordEntity {

    @Id
    @Column(name = "course_id")
    private UUID courseId;

    @Column(name = "archived_at", nullable = false)
    private Instant archivedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "warning_sent_at")
    private Instant warningSentAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note", columnDefinition = "TEXT")
    private String decisionNote;

    @Column(name = "extended_until")
    private Instant extendedUntil;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseRetentionRecordEntity() {
    }

    public static CourseRetentionRecordEntity registerArchived(
            UUID courseId, Instant archivedAt, Instant expiresAt, Instant now
    ) {
        CourseRetentionRecordEntity e = new CourseRetentionRecordEntity();
        e.courseId = courseId;
        e.archivedAt = archivedAt;
        e.expiresAt = expiresAt;
        e.status = "ACTIVE_RETENTION";
        e.updatedAt = now;
        return e;
    }

    public void markPendingDecision(Instant now) {
        this.status = "PENDING_DECISION";
        if (this.warningSentAt == null) {
            this.warningSentAt = now;
        }
        this.updatedAt = now;
    }

    public void extend(Instant newUntil, UUID adminId, String note, Instant now) {
        this.status = "EXTENDED";
        this.expiresAt = newUntil;
        this.extendedUntil = newUntil;
        this.decidedBy = adminId;
        this.decidedAt = now;
        this.decisionNote = note;
        this.updatedAt = now;
    }

    public void markAnonymized(UUID adminId, String note, Instant now) {
        this.status = "ANONYMIZED";
        this.decidedBy = adminId;
        this.decidedAt = now;
        this.decisionNote = note;
        this.updatedAt = now;
    }

    public UUID getCourseId() { return courseId; }
    public Instant getArchivedAt() { return archivedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getStatus() { return status; }
    public Instant getWarningSentAt() { return warningSentAt; }
    public UUID getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecisionNote() { return decisionNote; }
    public Instant getExtendedUntil() { return extendedUntil; }
    public Instant getUpdatedAt() { return updatedAt; }
}
