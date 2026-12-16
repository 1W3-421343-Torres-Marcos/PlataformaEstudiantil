package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "email_delivery_logs")
public class EmailDeliveryLogEntity {

    @Id
    @Column(nullable = false)
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "event_type", nullable = false, length = 96)
    private String eventType;

    @Column(name = "recipient_email", nullable = false, length = 255)
    private String recipientEmail;

    @Column(nullable = false, length = 255)
    private String subject;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(nullable = false)
    private boolean active;

    protected EmailDeliveryLogEntity() {
    }

    public static EmailDeliveryLogEntity record(
            UUID eventId,
            String eventType,
            String recipientEmail,
            String subject,
            String status,
            String errorMessage,
            Instant now
    ) {
        EmailDeliveryLogEntity entity = new EmailDeliveryLogEntity();
        entity.id = UUID.randomUUID();
        entity.eventId = eventId;
        entity.eventType = eventType;
        entity.recipientEmail = recipientEmail;
        entity.subject = subject;
        entity.status = status;
        entity.errorMessage = errorMessage != null && errorMessage.length() > 500
                ? errorMessage.substring(0, 500)
                : errorMessage;
        entity.sentAt = now;
        entity.active = true;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public String getSubject() {
        return subject;
    }

    public String getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public boolean isActive() {
        return active;
    }
}
