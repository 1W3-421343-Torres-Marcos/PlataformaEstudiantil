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
@Table(name = "course_closure_audit")
public class CourseClosureAuditEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false, updatable = false)
    private UUID courseId;

    @Column(name = "actor_user_id", nullable = false, updatable = false)
    private UUID actorUserId;

    @Column(nullable = false, updatable = false, length = 64)
    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "summary_json", columnDefinition = "jsonb", nullable = false, updatable = false)
    private JsonNode summaryJson;

    @Column(name = "correlation_id", updatable = false, length = 128)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CourseClosureAuditEntity() {
    }

    public static CourseClosureAuditEntity record(
            UUID courseId,
            UUID actorUserId,
            String action,
            JsonNode summaryJson,
            String correlationId,
            Instant now
    ) {
        CourseClosureAuditEntity entity = new CourseClosureAuditEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.actorUserId = actorUserId;
        entity.action = action;
        entity.summaryJson = summaryJson;
        entity.correlationId = correlationId;
        entity.createdAt = now;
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

    public String getAction() {
        return action;
    }

    public JsonNode getSummaryJson() {
        return summaryJson;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
