package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_channels")
public class ChatChannelEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "channel_type", nullable = false, length = 24)
    private String channelType;

    @Column(name = "collection_name", nullable = false, length = 24)
    private String collectionName;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "participant_a_id")
    private UUID participantAId;

    @Column(name = "participant_b_id")
    private UUID participantBId;

    @Column(name = "last_sequence_number", nullable = false)
    private long lastSequenceNumber;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    protected ChatChannelEntity() {
    }

    public static ChatChannelEntity create(
            UUID courseId,
            String channelType,
            String collectionName,
            String title,
            UUID participantAId,
            UUID participantBId,
            Instant now
    ) {
        ChatChannelEntity entity = new ChatChannelEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.channelType = channelType;
        entity.collectionName = collectionName;
        entity.title = title;
        entity.participantAId = participantAId;
        entity.participantBId = participantBId;
        entity.lastSequenceNumber = 0L;
        entity.createdAt = now;
        entity.active = true;
        return entity;
    }

    public long nextSequenceNumber() {
        this.lastSequenceNumber += 1L;
        return this.lastSequenceNumber;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public String getChannelType() {
        return channelType;
    }

    public String getCollectionName() {
        return collectionName;
    }

    public String getTitle() {
        return title;
    }

    public UUID getParticipantAId() {
        return participantAId;
    }

    public UUID getParticipantBId() {
        return participantBId;
    }

    public long getLastSequenceNumber() {
        return lastSequenceNumber;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isActive() {
        return active;
    }
}
