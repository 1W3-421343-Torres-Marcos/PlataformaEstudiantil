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
@Table(name = "course_roster_entries")
public class CourseRosterEntryEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(nullable = false, length = 64)
    private String legajo;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseRosterEntryEntity() {
    }

    public static CourseRosterEntryEntity create(UUID courseId, String legajo, String email, UUID createdBy, Instant now) {
        CourseRosterEntryEntity entry = new CourseRosterEntryEntity();
        entry.id = UUID.randomUUID();
        entry.courseId = courseId;
        entry.legajo = legajo.trim();
        entry.email = email.trim().toLowerCase();
        entry.active = true;
        entry.createdBy = createdBy;
        entry.createdAt = now;
        entry.updatedAt = now;
        return entry;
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

    public void update(String legajo, String email) {
        this.legajo = legajo.trim();
        this.email = email.trim().toLowerCase();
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

    public String getLegajo() {
        return legajo;
    }

    public String getEmail() {
        return email;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
