package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.ChatPurgeTombstoneEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatPurgeTombstoneRepository extends JpaRepository<ChatPurgeTombstoneEntity, UUID> {

    List<ChatPurgeTombstoneEntity> findByCourseId(UUID courseId);

    boolean existsByPurgedMessageId(String purgedMessageId);
}
