package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_moderation_appeals")
public class ChatModerationAppealEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "channel_id", nullable = false)
    private UUID channelId;

    @Column(name = "message_id", nullable = false, length = 64)
    private String messageId;

    @Column(name = "collection_name", nullable = false, length = 24)
    private String collectionName;

    @Column(name = "author_user_id", nullable = false)
    private UUID authorUserId;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "resolution_note", columnDefinition = "TEXT")
    private String resolutionNote;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ChatModerationAppealEntity() {
    }

    public static ChatModerationAppealEntity open(
            UUID courseId,
            UUID channelId,
            String messageId,
            String collectionName,
            UUID authorUserId,
            String reason,
            Instant now
    ) {
        ChatModerationAppealEntity entity = new ChatModerationAppealEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.channelId = channelId;
        entity.messageId = messageId;
        entity.collectionName = collectionName;
        entity.authorUserId = authorUserId;
        entity.reason = reason;
        entity.status = "OPEN";
        entity.createdAt = now;
        return entity;
    }

    public void resolve(String newStatus, String note, UUID resolverId, Instant now) {
        this.status = newStatus;
        this.resolutionNote = note;
        this.resolvedBy = resolverId;
        this.resolvedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getChannelId() {
        return channelId;
    }

    public String getMessageId() {
        return messageId;
    }

    public String getCollectionName() {
        return collectionName;
    }

    public UUID getAuthorUserId() {
        return authorUserId;
    }

    public String getReason() {
        return reason;
    }

    public String getStatus() {
        return status;
    }

    public String getResolutionNote() {
        return resolutionNote;
    }

    public UUID getResolvedBy() {
        return resolvedBy;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
