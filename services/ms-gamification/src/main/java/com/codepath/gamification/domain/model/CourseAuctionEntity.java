package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "course_auctions")
public class CourseAuctionEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "item_type", nullable = false, length = 24)
    private String itemType;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "min_bid_coins", nullable = false)
    private int minBidCoins;

    @Column(name = "highest_bid_coins", nullable = false)
    private int highestBidCoins;

    @Column(name = "highest_bidder_user_id")
    private UUID highestBidderUserId;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "winner_user_id")
    private UUID winnerUserId;

    @Column(name = "winning_bid_coins")
    private Integer winningBidCoins;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected CourseAuctionEntity() {
    }

    public static CourseAuctionEntity open(
            UUID courseId,
            UUID createdBy,
            String itemType,
            String title,
            String description,
            int minBidCoins,
            Instant endsAt,
            Instant now
    ) {
        CourseAuctionEntity e = new CourseAuctionEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.createdBy = createdBy;
        e.itemType = itemType;
        e.title = title;
        e.description = description;
        e.minBidCoins = Math.max(1, minBidCoins);
        e.highestBidCoins = 0;
        e.status = "OPEN";
        e.endsAt = endsAt;
        e.createdAt = now;
        return e;
    }

    public void updateLeader(UUID bidderUserId, int amountCoins) {
        this.highestBidderUserId = bidderUserId;
        this.highestBidCoins = amountCoins;
    }

    public void close(Instant now) {
        this.status = "CLOSED";
        this.winnerUserId = this.highestBidderUserId;
        this.winningBidCoins = this.highestBidderUserId != null ? this.highestBidCoins : null;
        this.closedAt = now;
    }

    public void cancel(Instant now) {
        this.status = "CANCELLED";
        this.closedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public String getItemType() {
        return itemType;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public int getMinBidCoins() {
        return minBidCoins;
    }

    public int getHighestBidCoins() {
        return highestBidCoins;
    }

    public UUID getHighestBidderUserId() {
        return highestBidderUserId;
    }

    public String getStatus() {
        return status;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public UUID getWinnerUserId() {
        return winnerUserId;
    }

    public Integer getWinningBidCoins() {
        return winningBidCoins;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
