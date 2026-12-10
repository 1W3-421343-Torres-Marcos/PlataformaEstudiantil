package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.ChallengeSubmissionEntity;
import com.codepath.academic.domain.model.SubmissionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ChallengeSubmissionRepository extends JpaRepository<ChallengeSubmissionEntity, UUID> {

    long countByCourseIdAndChallengeIdAndStudentUserId(UUID courseId, UUID challengeId, UUID studentUserId);

    boolean existsByCourseIdAndChallengeIdAndStudentUserIdAndStatus(
            UUID courseId,
            UUID challengeId,
            UUID studentUserId,
            SubmissionStatus status
    );

    List<ChallengeSubmissionEntity> findByCourseIdAndChallengeIdAndStudentUserIdOrderByAttemptNumberDesc(
            UUID courseId,
            UUID challengeId,
            UUID studentUserId
    );

    @Query("""
            SELECT DISTINCT s.challengeId
            FROM ChallengeSubmissionEntity s
            WHERE s.courseId = :courseId
              AND s.studentUserId = :studentUserId
              AND s.status = com.codepath.academic.domain.model.SubmissionStatus.PASSED
            """)
    List<UUID> findPassedChallengeIdsByCourseIdAndStudentUserId(
            @Param("courseId") UUID courseId,
            @Param("studentUserId") UUID studentUserId
    );
}
