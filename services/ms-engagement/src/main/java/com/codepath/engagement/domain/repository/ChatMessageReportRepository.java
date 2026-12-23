package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.ChatMessageReportEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatMessageReportRepository extends JpaRepository<ChatMessageReportEntity, UUID> {

    List<ChatMessageReportEntity> findByCourseIdAndStatusOrderByCreatedAtAsc(UUID courseId, String status);

    List<ChatMessageReportEntity> findByChannelIdAndStatus(UUID channelId, String status);
}
