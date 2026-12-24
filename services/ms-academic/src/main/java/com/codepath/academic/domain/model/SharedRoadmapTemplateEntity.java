package com.codepath.academic.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shared_roadmap_templates")
public class SharedRoadmapTemplateEntity {

    @Id
    private UUID id;

    @Column(name = "source_course_id", nullable = false)
    private UUID sourceCourseId;

    @Column(name = "proposed_by", nullable = false)
    private UUID proposedBy;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "snapshot_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode snapshotJson;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "moderation_note", columnDefinition = "TEXT")
    private String moderationNote;

    @Column(name = "moderated_by")
    private UUID moderatedBy;

    @Column(name = "moderated_at")
    private Instant moderatedAt;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SharedRoadmapTemplateEntity() {
    }

    public static SharedRoadmapTemplateEntity propose(
            UUID sourceCourseId,
            UUID proposedBy,
            String title,
            String description,
            JsonNode snapshotJson,
            Instant now
    ) {
        SharedRoadmapTemplateEntity e = new SharedRoadmapTemplateEntity();
        e.id = UUID.randomUUID();
        e.sourceCourseId = sourceCourseId;
        e.proposedBy = proposedBy;
        e.title = title.trim();
        e.description = description;
        e.snapshotJson = snapshotJson;
        e.status = "PENDING_MODERATION";
        e.active = true;
        e.createdAt = now;
        e.updatedAt = now;
        return e;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void moderate(String newStatus, String note, UUID adminId, Instant now) {
        this.status = newStatus;
        this.moderationNote = note;
        this.moderatedBy = adminId;
        this.moderatedAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getSourceCourseId() { return sourceCourseId; }
    public UUID getProposedBy() { return proposedBy; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public JsonNode getSnapshotJson() { return snapshotJson; }
    public String getStatus() { return status; }
    public String getModerationNote() { return moderationNote; }
    public UUID getModeratedBy() { return moderatedBy; }
    public Instant getModeratedAt() { return moderatedAt; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
}
