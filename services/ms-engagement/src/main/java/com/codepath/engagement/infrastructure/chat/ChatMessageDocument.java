package com.codepath.engagement.infrastructure.chat;

import org.springframework.data.annotation.Id;

import java.time.Instant;
import java.util.List;

/**
 * Documento de chat persistido via MongoTemplate exclusivamente en
 * "chat_social" (alumno-alumno) o "chat_academic" (con docente/admin).
 */
public class ChatMessageDocument {

    @Id
    private String id;
    private String channelId;
    private String courseId;
    private long sequenceNumber;
    private String senderUserId;
    private String senderRole;
    private String content;
    private String replyToMessageId;
    private String quoteText;
    private String deliveryStatus;
    private String moderationSeverity;
    private List<String> moderationCategories;
    private Instant createdAt;

    public ChatMessageDocument() {
    }

    public ChatMessageDocument(
            String id,
            String channelId,
            String courseId,
            long sequenceNumber,
            String senderUserId,
            String senderRole,
            String content,
            String replyToMessageId,
            String quoteText,
            String deliveryStatus,
            String moderationSeverity,
            List<String> moderationCategories,
            Instant createdAt
    ) {
        this.id = id;
        this.channelId = channelId;
        this.courseId = courseId;
        this.sequenceNumber = sequenceNumber;
        this.senderUserId = senderUserId;
        this.senderRole = senderRole;
        this.content = content;
        this.replyToMessageId = replyToMessageId;
        this.quoteText = quoteText;
        this.deliveryStatus = deliveryStatus;
        this.moderationSeverity = moderationSeverity;
        this.moderationCategories = moderationCategories;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getChannelId() {
        return channelId;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public String getCourseId() {
        return courseId;
    }

    public void setCourseId(String courseId) {
        this.courseId = courseId;
    }

    public long getSequenceNumber() {
        return sequenceNumber;
    }

    public void setSequenceNumber(long sequenceNumber) {
        this.sequenceNumber = sequenceNumber;
    }

    public String getSenderUserId() {
        return senderUserId;
    }

    public void setSenderUserId(String senderUserId) {
        this.senderUserId = senderUserId;
    }

    public String getSenderRole() {
        return senderRole;
    }

    public void setSenderRole(String senderRole) {
        this.senderRole = senderRole;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getReplyToMessageId() {
        return replyToMessageId;
    }

    public void setReplyToMessageId(String replyToMessageId) {
        this.replyToMessageId = replyToMessageId;
    }

    public String getQuoteText() {
        return quoteText;
    }

    public void setQuoteText(String quoteText) {
        this.quoteText = quoteText;
    }

    public String getDeliveryStatus() {
        return deliveryStatus;
    }

    public void setDeliveryStatus(String deliveryStatus) {
        this.deliveryStatus = deliveryStatus;
    }

    public String getModerationSeverity() {
        return moderationSeverity;
    }

    public void setModerationSeverity(String moderationSeverity) {
        this.moderationSeverity = moderationSeverity;
    }

    public List<String> getModerationCategories() {
        return moderationCategories;
    }

    public void setModerationCategories(List<String> moderationCategories) {
        this.moderationCategories = moderationCategories;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
