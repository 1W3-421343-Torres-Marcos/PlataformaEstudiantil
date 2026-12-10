package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.ChallengeSubmissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChallengeSubmissionRepository extends JpaRepository<ChallengeSubmissionEntity, UUID> {

    long countByCourseIdAndChallengeIdAndStudentUserId(UUID courseId, UUID challengeId, UUID studentUserId);

    List<ChallengeSubmissionEntity> findByCourseIdAndChallengeIdAndStudentUserIdOrderByAttemptNumberDesc(
            UUID courseId,
            UUID challengeId,
            UUID studentUserId
    );
}
