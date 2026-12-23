package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseAdditionalTourCompletionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CourseAdditionalTourCompletionRepository
        extends JpaRepository<CourseAdditionalTourCompletionEntity, CourseAdditionalTourCompletionEntity.CompletionId> {

    List<CourseAdditionalTourCompletionEntity> findByIdUserIdAndIdTourIdIn(UUID userId, Collection<UUID> tourIds);
}
