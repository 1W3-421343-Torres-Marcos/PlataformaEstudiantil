package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.StudentCourseBadgeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentCourseBadgeRepository extends JpaRepository<StudentCourseBadgeEntity, UUID> {

    List<StudentCourseBadgeEntity> findByCourseIdAndStudentUserIdOrderByAwardedAtDesc(UUID courseId, UUID studentUserId);

    Optional<StudentCourseBadgeEntity> findByCourseIdAndStudentUserIdAndBadgeCode(UUID courseId, UUID studentUserId, String badgeCode);

    boolean existsByCourseIdAndStudentUserIdAndBadgeCode(UUID courseId, UUID studentUserId, String badgeCode);

    long countByCourseIdAndStudentUserIdAndFeaturedTrue(UUID courseId, UUID studentUserId);
}
