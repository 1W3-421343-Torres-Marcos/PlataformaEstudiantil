package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.CourseRetentionRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CourseRetentionRecordRepository extends JpaRepository<CourseRetentionRecordEntity, UUID> {

    List<CourseRetentionRecordEntity> findAllByOrderByExpiresAtAsc();
}
