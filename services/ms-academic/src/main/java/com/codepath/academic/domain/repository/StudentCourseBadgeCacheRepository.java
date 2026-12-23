package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.StudentCourseBadgeCacheEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StudentCourseBadgeCacheRepository
        extends JpaRepository<StudentCourseBadgeCacheEntity, StudentCourseBadgeCacheEntity.BadgeCacheId> {

    List<StudentCourseBadgeCacheEntity> findByIdCourseIdAndIdStudentUserId(UUID courseId, UUID studentUserId);
}
