package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "badge_definitions")
public class BadgeDefinitionEntity {

    @Id
    @Column(length = 64)
    private String code;

    @Column(name = "course_id")
    private UUID courseId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "icon_key", nullable = false, length = 48)
    private String iconKey;

    @Column(nullable = false, length = 32)
    private String category;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BadgeDefinitionEntity() {
    }

    public String getCode() {
        return code;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getIconKey() {
        return iconKey;
    }

    public String getCategory() {
        return category;
    }

    public boolean isActive() {
        return active;
    }
}
