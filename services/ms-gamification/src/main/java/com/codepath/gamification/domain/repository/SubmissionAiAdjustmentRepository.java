package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.SubmissionAiAdjustmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SubmissionAiAdjustmentRepository extends JpaRepository<SubmissionAiAdjustmentEntity, UUID> {
}
