package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseMandatoryChallengeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CourseMandatoryChallengeRepository extends JpaRepository<CourseMandatoryChallengeEntity, CourseMandatoryChallengeEntity.CourseMandatoryChallengeId> {

    List<CourseMandatoryChallengeEntity> findByCourseId(UUID courseId);

    void deleteByCourseId(UUID courseId);
}
