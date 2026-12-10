package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseClosureAuditEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CourseClosureAuditRepository extends JpaRepository<CourseClosureAuditEntity, UUID> {

    List<CourseClosureAuditEntity> findByCourseIdOrderByCreatedAtDesc(UUID courseId);
}
