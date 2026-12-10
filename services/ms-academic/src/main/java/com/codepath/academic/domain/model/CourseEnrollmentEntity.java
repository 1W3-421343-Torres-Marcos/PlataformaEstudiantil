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
@Table(name = "course_enrollments")
public class CourseEnrollmentEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false)
    private UUID studentUserId;

    @Column(nullable = false, length = 64)
    private String legajo;

    @Column(nullable = false, length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private EnrollmentStatus status;

    @Column(name = "exception_reason", columnDefinition = "TEXT")
    private String exceptionReason;

    @Column(name = "exception_granted_by")
    private UUID exceptionGrantedBy;

    @Column(name = "exception_granted_at")
    private Instant exceptionGrantedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseEnrollmentEntity() {
    }

    public static CourseEnrollmentEntity create(
            UUID courseId,
            UUID studentUserId,
            String legajo,
            String email,
            EnrollmentStatus status,
            Instant now
    ) {
        CourseEnrollmentEntity entity = new CourseEnrollmentEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.studentUserId = studentUserId;
        entity.legajo = legajo.trim();
        entity.email = email.trim().toLowerCase();
        entity.status = status;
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

    public void markValidated() {
        this.status = EnrollmentStatus.VALIDATED;
    }

    public void grantException(String reason, UUID grantedBy, Instant when) {
        this.status = EnrollmentStatus.EXCEPTION_GRANTED;
        this.exceptionReason = reason.trim();
        this.exceptionGrantedBy = grantedBy;
        this.exceptionGrantedAt = when;
    }

    public boolean hasCourseAccess() {
        return this.status == EnrollmentStatus.VALIDATED || this.status == EnrollmentStatus.EXCEPTION_GRANTED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getStudentUserId() {
        return studentUserId;
    }

    public String getLegajo() {
        return legajo;
    }

    public String getEmail() {
        return email;
    }

    public EnrollmentStatus getStatus() {
        return status;
    }

    public String getExceptionReason() {
        return exceptionReason;
    }

    public UUID getExceptionGrantedBy() {
        return exceptionGrantedBy;
    }

    public Instant getExceptionGrantedAt() {
        return exceptionGrantedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
