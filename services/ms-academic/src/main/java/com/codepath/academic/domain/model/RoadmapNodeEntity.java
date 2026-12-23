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
@Table(name = "roadmap_nodes")
public class RoadmapNodeEntity {

    @Id
    private UUID id;

    @Column(name = "section_id", nullable = false)
    private UUID sectionId;

    @Column(name = "challenge_id")
    private UUID challengeId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "order_index", nullable = false)
    private int orderIndex;

    @Column(nullable = false)
    private boolean mandatory;

    @Column(name = "pos_x", nullable = false)
    private double posX;

    @Column(name = "pos_y", nullable = false)
    private double posY;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RoadmapNodeEntity() {
    }

    public static RoadmapNodeEntity create(
            UUID sectionId,
            UUID challengeId,
            String title,
            int orderIndex,
            boolean mandatory,
            Instant now
    ) {
        RoadmapNodeEntity entity = new RoadmapNodeEntity();
        entity.id = UUID.randomUUID();
        entity.sectionId = sectionId;
        entity.challengeId = challengeId;
        entity.title = title.trim();
        entity.orderIndex = orderIndex;
        entity.mandatory = mandatory;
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

    public void updatePosition(double posX, double posY) {
        this.posX = posX;
        this.posY = posY;
    }

    public void deactivate(Instant when) {
        this.active = false;
        this.deletedAt = when;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSectionId() {
        return sectionId;
    }

    public UUID getChallengeId() {
        return challengeId;
    }

    public String getTitle() {
        return title;
    }

    public int getOrderIndex() {
        return orderIndex;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public double getPosX() {
        return posX;
    }

    public double getPosY() {
        return posY;
    }

    public boolean isActive() {
        return active;
    }
}
