package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.SurveyCompletionEntity;
import com.codepath.engagement.domain.model.SurveyCompletionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SurveyCompletionRepository extends JpaRepository<SurveyCompletionEntity, UUID> {

    Optional<SurveyCompletionEntity> findBySurveyPeriodIdAndUserId(UUID surveyPeriodId, UUID userId);

    boolean existsBySurveyPeriodIdAndUserId(UUID surveyPeriodId, UUID userId);

    List<SurveyCompletionEntity> findByUserId(UUID userId);

    long countBySurveyPeriodIdAndStatus(UUID surveyPeriodId, SurveyCompletionStatus status);
}
