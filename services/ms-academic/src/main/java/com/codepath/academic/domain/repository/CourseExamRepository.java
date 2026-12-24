package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseExamEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseExamRepository extends JpaRepository<CourseExamEntity, UUID> {

    List<CourseExamEntity> findByCourseIdAndActiveTrueOrderByStartsAtAsc(UUID courseId);

    Optional<CourseExamEntity> findByIdAndCourseIdAndActiveTrue(UUID id, UUID courseId);
}
