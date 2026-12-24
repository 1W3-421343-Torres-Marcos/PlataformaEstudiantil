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
@Table(name = "course_exams")
public class CourseExamEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "challenge_ids_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode challengeIdsJson;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseExamEntity() {
    }

    public static CourseExamEntity create(
            UUID courseId,
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            JsonNode challengeIdsJson,
            UUID createdBy,
            Instant now
    ) {
        CourseExamEntity e = new CourseExamEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.title = title.trim();
        e.description = description;
        e.startsAt = startsAt;
        e.endsAt = endsAt;
        e.challengeIdsJson = challengeIdsJson;
        e.createdBy = createdBy;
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

    public void updateWindow(String title, String description, Instant startsAt, Instant endsAt, JsonNode challengeIdsJson) {
        this.title = title.trim();
        this.description = description;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.challengeIdsJson = challengeIdsJson;
    }

    public void deactivate() {
        this.active = false;
    }

    public UUID getId() { return id; }
    public UUID getCourseId() { return courseId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public JsonNode getChallengeIdsJson() { return challengeIdsJson; }
    public UUID getCreatedBy() { return createdBy; }
    public boolean isActive() { return active; }
}
