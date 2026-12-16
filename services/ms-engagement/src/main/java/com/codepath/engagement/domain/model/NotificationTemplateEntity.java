package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_templates")
public class NotificationTemplateEntity {

    @Id
    @Column(nullable = false)
    private UUID id;

    @Column(name = "course_id")
    private UUID courseId;

    @Column(name = "event_type", nullable = false, length = 96)
    private String eventType;

    @Column(name = "title_template", nullable = false, length = 255)
    private String titleTemplate;

    @Column(name = "body_template", nullable = false, columnDefinition = "text")
    private String bodyTemplate;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotificationTemplateEntity() {
    }

    public static NotificationTemplateEntity createCourseOverride(
            UUID courseId,
            String eventType,
            String titleTemplate,
            String bodyTemplate,
            boolean enabled,
            UUID updatedBy,
            Instant now
    ) {
        NotificationTemplateEntity entity = new NotificationTemplateEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.eventType = eventType;
        entity.titleTemplate = titleTemplate;
        entity.bodyTemplate = bodyTemplate;
        entity.enabled = enabled;
        entity.updatedBy = updatedBy;
        entity.updatedAt = now;
        return entity;
    }

    public void update(String titleTemplate, String bodyTemplate, boolean enabled, UUID updatedBy, Instant now) {
        this.titleTemplate = titleTemplate;
        this.bodyTemplate = bodyTemplate;
        this.enabled = enabled;
        this.updatedBy = updatedBy;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getTitleTemplate() {
        return titleTemplate;
    }

    public String getBodyTemplate() {
        return bodyTemplate;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
