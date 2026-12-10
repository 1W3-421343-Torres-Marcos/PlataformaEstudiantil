package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "roadmap_sections")
public class RoadmapSectionEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "order_index", nullable = false)
    private int orderIndex;

    @Column(name = "unlock_xp_threshold", nullable = false)
    private int unlockXpThreshold;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RoadmapSectionEntity() {
    }

    public static RoadmapSectionEntity create(
            UUID courseId,
            String title,
            String description,
            int orderIndex,
            int unlockXpThreshold,
            Instant now
    ) {
        RoadmapSectionEntity entity = new RoadmapSectionEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.title = title.trim();
        entity.description = description;
        entity.orderIndex = orderIndex;
        entity.unlockXpThreshold = unlockXpThreshold;
        entity.active = true;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void update(String title, String description, int unlockXpThreshold) {
        this.title = title.trim();
        this.description = description;
        this.unlockXpThreshold = unlockXpThreshold;
    }

    public void deactivate(Instant when) {
        this.active = false;
        this.deletedAt = when;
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

    public int getOrderIndex() {
        return orderIndex;
    }

    public int getUnlockXpThreshold() {
        return unlockXpThreshold;
    }

    public boolean isActive() {
        return active;
    }
}
