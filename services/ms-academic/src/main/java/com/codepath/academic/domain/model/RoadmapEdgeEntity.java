package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "roadmap_edges")
public class RoadmapEdgeEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "source_section_id", nullable = false)
    private UUID sourceSectionId;

    @Column(name = "target_section_id", nullable = false)
    private UUID targetSectionId;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RoadmapEdgeEntity() {
    }

    public static RoadmapEdgeEntity create(UUID courseId, UUID sourceSectionId, UUID targetSectionId, Instant now) {
        RoadmapEdgeEntity e = new RoadmapEdgeEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.sourceSectionId = sourceSectionId;
        e.targetSectionId = targetSectionId;
        e.active = true;
        e.createdAt = now;
        return e;
    }

    public void deactivate(Instant now) {
        this.active = false;
        this.deletedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getSourceSectionId() {
        return sourceSectionId;
    }

    public UUID getTargetSectionId() {
        return targetSectionId;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
