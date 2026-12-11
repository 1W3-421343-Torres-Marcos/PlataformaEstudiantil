package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "courses")
public class CourseEntity {

    @Id
    private UUID id;

    @Column(length = 64)
    private String code;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "template_code", length = 64)
    private String templateCode;

    @Column(name = "professor_id", nullable = false)
    private UUID professorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CourseStatus status;

    @Column(name = "invite_code", nullable = false, unique = true, length = 32)
    private String inviteCode;

    @Column(name = "invite_code_rotated_at", nullable = false)
    private Instant inviteCodeRotatedAt;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "planned_start_date")
    private Instant plannedStartDate;

    protected CourseEntity() {
    }

    public static CourseEntity createDraft(
            UUID id,
            String code,
            String title,
            String description,
            String templateCode,
            UUID professorId,
            String inviteCode,
            Instant now
    ) {
        CourseEntity course = new CourseEntity();
        course.id = id;
        course.code = code;
        course.title = title;
        course.description = description;
        course.templateCode = templateCode;
        course.professorId = professorId;
        course.status = CourseStatus.DRAFT;
        course.inviteCode = inviteCode;
        course.inviteCodeRotatedAt = now;
        course.active = true;
        course.createdAt = now;
        course.updatedAt = now;
        return course;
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

    public void rotateInviteCode(String newCode, Instant now) {
        this.inviteCode = newCode;
        this.inviteCodeRotatedAt = now;
    }

    public void activate() {
        this.status = CourseStatus.ACTIVE;
    }

    public void archive(Instant when) {
        this.status = CourseStatus.ARCHIVED;
        this.archivedAt = when;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public UUID getProfessorId() {
        return professorId;
    }

    public CourseStatus getStatus() {
        return status;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public Instant getInviteCodeRotatedAt() {
        return inviteCodeRotatedAt;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public Instant getPlannedStartDate() {
        return plannedStartDate;
    }

    public void updatePlannedStartDate(Instant plannedStartDate) {
        this.plannedStartDate = plannedStartDate;
    }
}
