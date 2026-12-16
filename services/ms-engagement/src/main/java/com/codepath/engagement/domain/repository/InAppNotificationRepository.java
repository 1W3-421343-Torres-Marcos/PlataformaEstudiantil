package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.InAppNotificationEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InAppNotificationRepository extends JpaRepository<InAppNotificationEntity, UUID> {

    List<InAppNotificationEntity> findByRecipientUserIdAndActiveTrueOrderByCreatedAtDesc(
            UUID recipientUserId, Pageable pageable);

    Optional<InAppNotificationEntity> findByIdAndRecipientUserIdAndActiveTrue(UUID id, UUID recipientUserId);

    long countByRecipientUserIdAndActiveTrueAndReadFalse(UUID recipientUserId);

    @Modifying
    @Query("""
            UPDATE InAppNotificationEntity n
            SET n.read = true, n.readAt = :readAt
            WHERE n.recipientUserId = :recipientUserId
              AND n.active = true
              AND n.read = false
            """)
    int markAllReadByRecipientUserId(@Param("recipientUserId") UUID recipientUserId, @Param("readAt") Instant readAt);
}
