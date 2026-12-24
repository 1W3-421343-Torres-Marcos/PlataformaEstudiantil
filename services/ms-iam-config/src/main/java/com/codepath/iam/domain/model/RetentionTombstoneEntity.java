package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "retention_tombstones")
public class RetentionTombstoneEntity {

    @Id
    @Column(name = "course_id")
    private UUID courseId;

    @Column(name = "anonymized_at", nullable = false)
    private Instant anonymizedAt;

    @Column(name = "decided_by", nullable = false)
    private UUID decidedBy;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    protected RetentionTombstoneEntity() {
    }

    public static RetentionTombstoneEntity create(UUID courseId, UUID decidedBy, String reason, Instant now) {
        RetentionTombstoneEntity t = new RetentionTombstoneEntity();
        t.courseId = courseId;
        t.decidedBy = decidedBy;
        t.reason = reason;
        t.anonymizedAt = now;
        return t;
    }

    public UUID getCourseId() { return courseId; }
    public Instant getAnonymizedAt() { return anonymizedAt; }
    public UUID getDecidedBy() { return decidedBy; }
    public String getReason() { return reason; }
}
