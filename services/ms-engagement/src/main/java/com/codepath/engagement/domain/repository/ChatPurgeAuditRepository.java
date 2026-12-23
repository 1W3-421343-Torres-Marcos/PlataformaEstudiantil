package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.ChatPurgeAuditEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatPurgeAuditRepository extends JpaRepository<ChatPurgeAuditEntity, UUID> {

    List<ChatPurgeAuditEntity> findByCourseIdOrderByExecutedAtDesc(UUID courseId);
}
