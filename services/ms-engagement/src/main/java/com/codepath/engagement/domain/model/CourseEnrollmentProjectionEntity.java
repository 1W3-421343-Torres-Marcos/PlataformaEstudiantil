package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "course_enrollments_projection")
public class CourseEnrollmentProjectionEntity {

    @EmbeddedId
    private CourseEnrollmentId id;

    @Column(length = 64)
    private String legajo;

    @Column(length = 255)
    private String email;

    @Column(name = "enrollment_status", nullable = false, length = 32)
    private String enrollmentStatus;

    @Column(name = "enrolled_at", nullable = false)
    private Instant enrolledAt;

    protected CourseEnrollmentProjectionEntity() {
    }

    public static CourseEnrollmentProjectionEntity create(
            UUID courseId,
            UUID studentUserId,
            String legajo,
            String email,
            String enrollmentStatus,
            Instant now
    ) {
        CourseEnrollmentProjectionEntity entity = new CourseEnrollmentProjectionEntity();
        entity.id = new CourseEnrollmentId(courseId, studentUserId);
        entity.legajo = legajo;
        entity.email = email != null ? email.trim().toLowerCase() : null;
        entity.enrollmentStatus = enrollmentStatus != null ? enrollmentStatus : "VALIDATED";
        entity.enrolledAt = now;
        return entity;
    }

    public void updateEnrollment(String legajo, String email, String status) {
        if (legajo != null && !legajo.isBlank()) {
            this.legajo = legajo.trim();
        }
        if (email != null && !email.isBlank()) {
            this.email = email.trim().toLowerCase();
        }
        if (status != null && !status.isBlank()) {
            this.enrollmentStatus = status.trim().toUpperCase();
        }
    }

    public CourseEnrollmentId getId() {
        return id;
    }

    public UUID getCourseId() {
        return id != null ? id.getCourseId() : null;
    }

    public UUID getStudentUserId() {
        return id != null ? id.getStudentUserId() : null;
    }

    public String getLegajo() {
        return legajo;
    }

    public String getEmail() {
        return email;
    }

    public String getEnrollmentStatus() {
        return enrollmentStatus;
    }

    public Instant getEnrolledAt() {
        return enrolledAt;
    }

    @Embeddable
    public static class CourseEnrollmentId implements Serializable {

        @Column(name = "course_id", nullable = false)
        private UUID courseId;

        @Column(name = "student_user_id", nullable = false)
        private UUID studentUserId;

        protected CourseEnrollmentId() {
        }

        public CourseEnrollmentId(UUID courseId, UUID studentUserId) {
            this.courseId = courseId;
            this.studentUserId = studentUserId;
        }

        public UUID getCourseId() {
            return courseId;
        }

        public UUID getStudentUserId() {
            return studentUserId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CourseEnrollmentId that)) return false;
            return Objects.equals(courseId, that.courseId) && Objects.equals(studentUserId, that.studentUserId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(courseId, studentUserId);
        }
    }
}
