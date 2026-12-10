package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "roster_audit_logs")
public class RosterAuditLogEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "actor_user_id", nullable = false)
    private UUID actorUserId;

    @Column(name = "actor_role", nullable = false, length = 16)
    private String actorRole;

    @Column(name = "student_user_id")
    private UUID studentUserId;

    @Column(nullable = false, length = 64)
    private String action;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RosterAuditLogEntity() {
    }

    public static RosterAuditLogEntity of(
            UUID courseId,
            UUID actorUserId,
            String actorRole,
            UUID studentUserId,
            String action,
            String reason,
            String correlationId,
            Map<String, Object> details
    ) {
        RosterAuditLogEntity entity = new RosterAuditLogEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.actorUserId = actorUserId;
        entity.actorRole = actorRole;
        entity.studentUserId = studentUserId;
        entity.action = action;
        entity.reason = reason;
        entity.correlationId = correlationId;
        entity.details = details != null ? Map.copyOf(details) : Map.of();
        entity.createdAt = Instant.now();
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public UUID getStudentUserId() {
        return studentUserId;
    }

    public String getAction() {
        return action;
    }

    public String getReason() {
        return reason;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Map<String, Object> getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
