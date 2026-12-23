package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.ChatModerationAppealEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatModerationAppealRepository extends JpaRepository<ChatModerationAppealEntity, UUID> {

    List<ChatModerationAppealEntity> findByCourseIdAndStatusOrderByCreatedAtAsc(UUID courseId, String status);

    List<ChatModerationAppealEntity> findByChannelIdAndStatus(UUID channelId, String status);

    boolean existsByMessageIdAndStatus(String messageId, String status);
}
