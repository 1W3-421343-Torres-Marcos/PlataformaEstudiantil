package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.UserEngagementProjectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserEngagementProjectionRepository extends JpaRepository<UserEngagementProjectionEntity, UUID> {
}
