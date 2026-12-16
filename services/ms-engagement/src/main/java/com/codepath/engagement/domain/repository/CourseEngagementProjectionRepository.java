package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.CourseEngagementProjectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CourseEngagementProjectionRepository extends JpaRepository<CourseEngagementProjectionEntity, UUID> {
}
