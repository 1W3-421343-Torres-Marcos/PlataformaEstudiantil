package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.CourseEnrollmentProjectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CourseEnrollmentProjectionRepository
        extends JpaRepository<CourseEnrollmentProjectionEntity, CourseEnrollmentProjectionEntity.CourseEnrollmentId> {

    List<CourseEnrollmentProjectionEntity> findByIdStudentUserId(UUID studentUserId);

    List<CourseEnrollmentProjectionEntity> findByIdCourseId(UUID courseId);

    long countByIdCourseId(UUID courseId);
}
