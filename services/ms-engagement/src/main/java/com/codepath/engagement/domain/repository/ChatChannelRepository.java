package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.ChatChannelEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatChannelRepository extends JpaRepository<ChatChannelEntity, UUID> {

    List<ChatChannelEntity> findByCourseIdAndActiveTrueOrderByCreatedAtAsc(UUID courseId);

    List<ChatChannelEntity> findByCourseIdAndCollectionNameAndActiveTrue(UUID courseId, String collectionName);

    Optional<ChatChannelEntity> findByCourseIdAndChannelTypeAndActiveTrue(UUID courseId, String channelType);

    @Query("""
            SELECT c FROM ChatChannelEntity c
            WHERE c.courseId = :courseId
              AND c.channelType IN ('DM_SOCIAL', 'DM_ACADEMIC')
              AND ((c.participantAId = :u1 AND c.participantBId = :u2)
                   OR (c.participantAId = :u2 AND c.participantBId = :u1))
            """)
    Optional<ChatChannelEntity> findDirectChannel(
            @Param("courseId") UUID courseId,
            @Param("u1") UUID u1,
            @Param("u2") UUID u2
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ChatChannelEntity c WHERE c.id = :id")
    Optional<ChatChannelEntity> findByIdForUpdate(@Param("id") UUID id);
}
