package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_purge_audits")
public class ChatPurgeAuditEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "trigger_reason", nullable = false, length = 48)
    private String triggerReason;

    @Column(name = "purged_count", nullable = false)
    private long purgedCount;

    @Column(name = "retained_count", nullable = false)
    private long retainedCount;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    protected ChatPurgeAuditEntity() {
    }

    public static ChatPurgeAuditEntity of(
            UUID courseId,
            String triggerReason,
            long purgedCount,
            long retainedCount,
            Instant now
    ) {
        ChatPurgeAuditEntity entity = new ChatPurgeAuditEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.triggerReason = triggerReason;
        entity.purgedCount = purgedCount;
        entity.retainedCount = retainedCount;
        entity.executedAt = now;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public String getTriggerReason() {
        return triggerReason;
    }

    public long getPurgedCount() {
        return purgedCount;
    }

    public long getRetainedCount() {
        return retainedCount;
    }

    public Instant getExecutedAt() {
        return executedAt;
    }
}
