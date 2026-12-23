package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "student_course_badges")
public class StudentCourseBadgeEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false)
    private UUID studentUserId;

    @Column(name = "badge_code", nullable = false, length = 64)
    private String badgeCode;

    @Column(nullable = false)
    private boolean featured;

    @Column(name = "awarded_by")
    private UUID awardedBy;

    @Column(name = "awarded_at", nullable = false)
    private Instant awardedAt;

    protected StudentCourseBadgeEntity() {
    }

    public static StudentCourseBadgeEntity create(
            UUID courseId,
            UUID studentUserId,
            String badgeCode,
            UUID awardedBy,
            Instant now
    ) {
        StudentCourseBadgeEntity e = new StudentCourseBadgeEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.studentUserId = studentUserId;
        e.badgeCode = badgeCode;
        e.featured = false;
        e.awardedBy = awardedBy;
        e.awardedAt = now;
        return e;
    }

    public void setFeatured(boolean featured) {
        this.featured = featured;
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

    public String getBadgeCode() {
        return badgeCode;
    }

    public boolean isFeatured() {
        return featured;
    }

    public UUID getAwardedBy() {
        return awardedBy;
    }

    public Instant getAwardedAt() {
        return awardedAt;
    }
}
