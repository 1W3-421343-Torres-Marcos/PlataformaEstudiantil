package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "student_completed_challenges")
public class StudentCompletedChallengeEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false, updatable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false, updatable = false)
    private UUID studentUserId;

    @Column(name = "challenge_id", nullable = false, updatable = false)
    private UUID challengeId;

    @Column(name = "completed_at", nullable = false, updatable = false)
    private Instant completedAt;

    protected StudentCompletedChallengeEntity() {
    }

    public static StudentCompletedChallengeEntity record(
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            Instant now
    ) {
        StudentCompletedChallengeEntity entity = new StudentCompletedChallengeEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.studentUserId = studentUserId;
        entity.challengeId = challengeId;
        entity.completedAt = now;
        return entity;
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

    public UUID getChallengeId() {
        return challengeId;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
