package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "course_mandatory_challenges")
@IdClass(CourseMandatoryChallengeEntity.CourseMandatoryChallengeId.class)
public class CourseMandatoryChallengeEntity {

    @Id
    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Id
    @Column(name = "challenge_id", nullable = false)
    private UUID challengeId;

    protected CourseMandatoryChallengeEntity() {
    }

    public static CourseMandatoryChallengeEntity of(UUID courseId, UUID challengeId) {
        CourseMandatoryChallengeEntity entity = new CourseMandatoryChallengeEntity();
        entity.courseId = courseId;
        entity.challengeId = challengeId;
        return entity;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getChallengeId() {
        return challengeId;
    }

    public record CourseMandatoryChallengeId(UUID courseId, UUID challengeId) implements Serializable {
    }
}
