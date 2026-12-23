package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "course_additional_tours")
public class CourseAdditionalTourEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(nullable = false, length = 24)
    private String format;

    @Column(name = "content_body", columnDefinition = "text")
    private String contentBody;

    @Column(name = "media_url", length = 1024)
    private String mediaUrl;

    @Column(name = "order_index", nullable = false)
    private int orderIndex;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseAdditionalTourEntity() {
    }

    public static CourseAdditionalTourEntity create(
            UUID courseId,
            String title,
            String description,
            String format,
            String contentBody,
            String mediaUrl,
            int orderIndex,
            UUID createdBy,
            Instant now
    ) {
        CourseAdditionalTourEntity e = new CourseAdditionalTourEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.title = title;
        e.description = description;
        e.format = format;
        e.contentBody = contentBody;
        e.mediaUrl = mediaUrl;
        e.orderIndex = orderIndex;
        e.active = true;
        e.createdBy = createdBy;
        e.createdAt = now;
        e.updatedAt = now;
        return e;
    }

    public void update(
            String title,
            String description,
            String format,
            String contentBody,
            String mediaUrl,
            int orderIndex,
            Instant now
    ) {
        this.title = title;
        this.description = description;
        this.format = format;
        this.contentBody = contentBody;
        this.mediaUrl = mediaUrl;
        this.orderIndex = orderIndex;
        this.updatedAt = now;
    }

    public void softDelete(Instant now) {
        this.active = false;
        this.deletedAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getFormat() {
        return format;
    }

    public String getContentBody() {
        return contentBody;
    }

    public String getMediaUrl() {
        return mediaUrl;
    }

    public int getOrderIndex() {
        return orderIndex;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
