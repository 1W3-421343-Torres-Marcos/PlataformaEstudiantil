package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseAdditionalTourEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseAdditionalTourRepository extends JpaRepository<CourseAdditionalTourEntity, UUID> {

    List<CourseAdditionalTourEntity> findByCourseIdAndActiveTrueOrderByOrderIndexAscCreatedAtAsc(UUID courseId);

    Optional<CourseAdditionalTourEntity> findByIdAndCourseIdAndActiveTrue(UUID id, UUID courseId);
}
