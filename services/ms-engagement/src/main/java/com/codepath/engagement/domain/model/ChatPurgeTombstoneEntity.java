package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_purge_tombstones")
public class ChatPurgeTombstoneEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "channel_id", nullable = false)
    private UUID channelId;

    @Column(name = "purged_message_id", nullable = false, length = 64, unique = true)
    private String purgedMessageId;

    @Column(name = "sequence_number", nullable = false)
    private long sequenceNumber;

    @Column(name = "purged_at", nullable = false)
    private Instant purgedAt;

    protected ChatPurgeTombstoneEntity() {
    }

    public static ChatPurgeTombstoneEntity of(
            UUID courseId,
            UUID channelId,
            String purgedMessageId,
            long sequenceNumber,
            Instant now
    ) {
        ChatPurgeTombstoneEntity entity = new ChatPurgeTombstoneEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.channelId = channelId;
        entity.purgedMessageId = purgedMessageId;
        entity.sequenceNumber = sequenceNumber;
        entity.purgedAt = now;
        return entity;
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

    public String getPurgedMessageId() {
        return purgedMessageId;
    }

    public long getSequenceNumber() {
        return sequenceNumber;
    }

    public Instant getPurgedAt() {
        return purgedAt;
    }
}
