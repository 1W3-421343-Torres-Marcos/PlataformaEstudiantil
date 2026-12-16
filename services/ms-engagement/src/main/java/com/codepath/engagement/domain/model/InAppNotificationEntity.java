package com.codepath.engagement.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "in_app_notifications")
public class InAppNotificationEntity {

    @Id
    @Column(nullable = false)
    private UUID id;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Column(name = "course_id")
    private UUID courseId;

    @Column(name = "event_type", nullable = false, length = 96)
    private String eventType;

    @Column(nullable = false, length = 16)
    private String severity;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode metadataJson;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private boolean active;

    protected InAppNotificationEntity() {
    }

    public static InAppNotificationEntity create(
            UUID recipientUserId,
            UUID courseId,
            String eventType,
            String severity,
            String title,
            String message,
            JsonNode metadataJson,
            Instant now
    ) {
        InAppNotificationEntity entity = new InAppNotificationEntity();
        entity.id = UUID.randomUUID();
        entity.recipientUserId = recipientUserId;
        entity.courseId = courseId;
        entity.eventType = eventType;
        entity.severity = severity != null ? severity : "INFO";
        entity.title = title;
        entity.message = message;
        entity.metadataJson = metadataJson != null ? metadataJson : JsonNodeFactory.instance.objectNode();
        entity.read = false;
        entity.createdAt = now;
        entity.active = true;
        return entity;
    }

    public void markRead(Instant now) {
        if (!this.read) {
            this.read = true;
            this.readAt = now;
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getRecipientUserId() {
        return recipientUserId;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getSeverity() {
        return severity;
    }

    public String getTitle() {
        return title;
    }

    public String getMessage() {
        return message;
    }

    public JsonNode getMetadataJson() {
        return metadataJson;
    }

    public boolean isRead() {
        return read;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isActive() {
        return active;
    }
}
