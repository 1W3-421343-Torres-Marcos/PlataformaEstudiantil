package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.model.SurveyPeriodEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SurveyPeriodRepository extends JpaRepository<SurveyPeriodEntity, UUID> {

    Optional<SurveyPeriodEntity> findBySurveyKindAndTargetScopeId(SurveyKind surveyKind, String targetScopeId);

    List<SurveyPeriodEntity> findBySurveyKindAndActiveTrue(SurveyKind surveyKind);

    List<SurveyPeriodEntity> findBySurveyKindAndTargetScopeIdInAndActiveTrue(
            SurveyKind surveyKind,
            List<String> targetScopeIds
    );
}
