package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.StudentCourseXpEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface StudentCourseXpRepository
        extends JpaRepository<StudentCourseXpEntity, StudentCourseXpEntity.StudentCourseXpId> {
}
