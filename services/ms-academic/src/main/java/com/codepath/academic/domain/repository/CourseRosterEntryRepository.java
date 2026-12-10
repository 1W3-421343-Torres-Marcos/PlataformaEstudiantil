package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseRosterEntryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseRosterEntryRepository extends JpaRepository<CourseRosterEntryEntity, UUID> {

    List<CourseRosterEntryEntity> findByCourseIdAndActiveTrueOrderByLegajoAsc(UUID courseId);

    Optional<CourseRosterEntryEntity> findByIdAndCourseIdAndActiveTrue(UUID id, UUID courseId);

    boolean existsByCourseIdAndLegajoIgnoreCaseAndActiveTrue(UUID courseId, String legajo);

    boolean existsByCourseIdAndEmailIgnoreCaseAndActiveTrue(UUID courseId, String email);

    boolean existsByCourseIdAndLegajoIgnoreCaseAndEmailIgnoreCaseAndActiveTrue(UUID courseId, String legajo, String email);

    long countByCourseIdAndActiveTrue(UUID courseId);
}
