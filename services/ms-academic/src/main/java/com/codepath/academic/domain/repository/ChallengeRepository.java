package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.ChallengeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChallengeRepository extends JpaRepository<ChallengeEntity, UUID> {

    List<ChallengeEntity> findByActiveTrueOrderByCreatedAtDesc();

    List<ChallengeEntity> findByLifeRecoveryPoolTrueAndActiveTrueOrderByCreatedAtAsc();

    List<ChallengeEntity> findByLlmGeneratedTrueAndOwnerStudentUserIdAndActiveTrueOrderByCreatedAtDesc(
            UUID ownerStudentUserId
    );

    Optional<ChallengeEntity> findByIdAndActiveTrue(UUID id);
}
