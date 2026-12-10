package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseEnrollmentEntity;
import com.codepath.academic.domain.model.EnrollmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseEnrollmentRepository extends JpaRepository<CourseEnrollmentEntity, UUID> {

    Optional<CourseEnrollmentEntity> findByCourseIdAndStudentUserId(UUID courseId, UUID studentUserId);

    Optional<CourseEnrollmentEntity> findByIdAndCourseId(UUID id, UUID courseId);

    List<CourseEnrollmentEntity> findByStudentUserIdOrderByCreatedAtDesc(UUID studentUserId);

    List<CourseEnrollmentEntity> findByCourseIdAndStatusOrderByCreatedAtAsc(UUID courseId, EnrollmentStatus status);

    List<CourseEnrollmentEntity> findByStatusOrderByExceptionGrantedAtDesc(EnrollmentStatus status);

    Optional<CourseEnrollmentEntity> findByCourseIdAndLegajoIgnoreCaseAndEmailIgnoreCase(
            UUID courseId,
            String legajo,
            String email
    );
}
