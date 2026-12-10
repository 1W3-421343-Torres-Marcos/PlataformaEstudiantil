package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.StudentCompletedChallengeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StudentCompletedChallengeRepository extends JpaRepository<StudentCompletedChallengeEntity, UUID> {

    boolean existsByCourseIdAndStudentUserIdAndChallengeId(UUID courseId, UUID studentUserId, UUID challengeId);

    List<StudentCompletedChallengeEntity> findByCourseId(UUID courseId);
}
