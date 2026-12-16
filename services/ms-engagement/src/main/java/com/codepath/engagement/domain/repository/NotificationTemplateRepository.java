package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.NotificationTemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplateEntity, UUID> {

    List<NotificationTemplateEntity> findByCourseIdIsNullOrderByEventTypeAsc();

    List<NotificationTemplateEntity> findByCourseIdOrderByEventTypeAsc(UUID courseId);

    Optional<NotificationTemplateEntity> findByCourseIdIsNullAndEventType(String eventType);

    Optional<NotificationTemplateEntity> findByCourseIdAndEventType(UUID courseId, String eventType);
}
