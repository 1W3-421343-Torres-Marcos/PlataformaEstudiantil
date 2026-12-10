package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseMandatoryChallengeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CourseMandatoryChallengeRepository extends JpaRepository<CourseMandatoryChallengeEntity, CourseMandatoryChallengeEntity.CourseMandatoryChallengeId> {

    void deleteByCourseId(UUID courseId);
}
