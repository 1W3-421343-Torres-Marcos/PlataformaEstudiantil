package com.codepath.academic.domain.model;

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
@Table(name = "student_course_badge_cache")
public class StudentCourseBadgeCacheEntity {

    @EmbeddedId
    private BadgeCacheId id;

    @Column(name = "awarded_at", nullable = false)
    private Instant awardedAt;

    protected StudentCourseBadgeCacheEntity() {
    }

    public static StudentCourseBadgeCacheEntity create(UUID courseId, UUID studentUserId, String badgeCode, Instant now) {
        StudentCourseBadgeCacheEntity e = new StudentCourseBadgeCacheEntity();
        e.id = new BadgeCacheId(courseId, studentUserId, badgeCode);
        e.awardedAt = now;
        return e;
    }

    public BadgeCacheId getId() {
        return id;
    }

    public Instant getAwardedAt() {
        return awardedAt;
    }

    @Embeddable
    public static class BadgeCacheId implements Serializable {
        @Column(name = "course_id")
        private UUID courseId;

        @Column(name = "student_user_id")
        private UUID studentUserId;

        @Column(name = "badge_code", length = 64)
        private String badgeCode;

        protected BadgeCacheId() {
        }

        public BadgeCacheId(UUID courseId, UUID studentUserId, String badgeCode) {
            this.courseId = courseId;
            this.studentUserId = studentUserId;
            this.badgeCode = badgeCode;
        }

        public UUID getCourseId() {
            return courseId;
        }

        public UUID getStudentUserId() {
            return studentUserId;
        }

        public String getBadgeCode() {
            return badgeCode;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BadgeCacheId that)) return false;
            return Objects.equals(courseId, that.courseId)
                    && Objects.equals(studentUserId, that.studentUserId)
                    && Objects.equals(badgeCode, that.badgeCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(courseId, studentUserId, badgeCode);
        }
    }
}
