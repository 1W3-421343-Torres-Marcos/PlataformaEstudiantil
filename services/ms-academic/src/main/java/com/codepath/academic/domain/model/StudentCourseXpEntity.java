package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "student_course_xp_cache")
@IdClass(StudentCourseXpEntity.StudentCourseXpId.class)
public class StudentCourseXpEntity {

    @Id
    @Column(name = "course_id")
    private UUID courseId;

    @Id
    @Column(name = "student_user_id")
    private UUID studentUserId;

    @Column(name = "total_xp", nullable = false)
    private int totalXp;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected StudentCourseXpEntity() {
    }

    public static StudentCourseXpEntity create(UUID courseId, UUID studentUserId, int totalXp, Instant now) {
        StudentCourseXpEntity entity = new StudentCourseXpEntity();
        entity.courseId = courseId;
        entity.studentUserId = studentUserId;
        entity.totalXp = totalXp;
        entity.updatedAt = now;
        return entity;
    }

    public void addXp(int delta, Instant now) {
        this.totalXp = Math.max(0, this.totalXp + delta);
        this.updatedAt = now;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getStudentUserId() {
        return studentUserId;
    }

    public int getTotalXp() {
        return totalXp;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public record StudentCourseXpId(UUID courseId, UUID studentUserId) implements Serializable {
    }
}
