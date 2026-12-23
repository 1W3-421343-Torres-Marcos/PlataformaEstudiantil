package com.codepath.academic.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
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

    @Column(name = "pos_x", nullable = false)
    private double posX;

    @Column(name = "pos_y", nullable = false)
    private double posY;

    @Column(name = "unlock_rule_type", nullable = false, length = 24)
    private String unlockRuleType;

    @Column(name = "unlock_badge_code", length = 64)
    private String unlockBadgeCode;

    @Column(name = "unlock_challenge_id")
    private UUID unlockChallengeId;

    @Column(name = "unlock_date")
    private Instant unlockDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "unlock_rules_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode unlockRulesJson;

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
        entity.posX = orderIndex * 300.0;
        entity.posY = 80.0;
        entity.unlockRuleType = "XP_THRESHOLD";
        entity.unlockRulesJson = JsonNodeFactory.instance.arrayNode();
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

    public void updateUnlockRule(
            String unlockRuleType,
            String unlockBadgeCode,
            UUID unlockChallengeId,
            Instant unlockDate,
            JsonNode unlockRulesJson
    ) {
        this.unlockRuleType = unlockRuleType != null ? unlockRuleType : "XP_THRESHOLD";
        this.unlockBadgeCode = unlockBadgeCode;
        this.unlockChallengeId = unlockChallengeId;
        this.unlockDate = unlockDate;
        this.unlockRulesJson = unlockRulesJson != null ? unlockRulesJson : JsonNodeFactory.instance.arrayNode();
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

    public double getPosX() {
        return posX;
    }

    public double getPosY() {
        return posY;
    }

    public String getUnlockRuleType() {
        return unlockRuleType;
    }

    public String getUnlockBadgeCode() {
        return unlockBadgeCode;
    }

    public UUID getUnlockChallengeId() {
        return unlockChallengeId;
    }

    public Instant getUnlockDate() {
        return unlockDate;
    }

    public JsonNode getUnlockRulesJson() {
        return unlockRulesJson;
    }

    public boolean isActive() {
        return active;
    }
}
