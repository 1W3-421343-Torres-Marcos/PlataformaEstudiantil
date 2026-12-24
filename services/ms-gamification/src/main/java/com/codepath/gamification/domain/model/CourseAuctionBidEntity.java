package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "course_auction_bids")
public class CourseAuctionBidEntity {

    @Id
    private UUID id;

    @Column(name = "auction_id", nullable = false)
    private UUID auctionId;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "bidder_user_id", nullable = false)
    private UUID bidderUserId;

    @Column(name = "amount_coins", nullable = false)
    private int amountCoins;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CourseAuctionBidEntity() {
    }

    public static CourseAuctionBidEntity hold(
            UUID auctionId,
            UUID courseId,
            UUID bidderUserId,
            int amountCoins,
            Instant now
    ) {
        CourseAuctionBidEntity b = new CourseAuctionBidEntity();
        b.id = UUID.randomUUID();
        b.auctionId = auctionId;
        b.courseId = courseId;
        b.bidderUserId = bidderUserId;
        b.amountCoins = amountCoins;
        b.status = "ACTIVE_HOLD";
        b.createdAt = now;
        return b;
    }

    public void markOutbidReleased() {
        this.status = "OUTBID_RELEASED";
    }

    public void markWonCaptured() {
        this.status = "WON_CAPTURED";
    }

    public void markCancelledReleased() {
        this.status = "CANCELLED_RELEASED";
    }

    public UUID getId() {
        return id;
    }

    public UUID getAuctionId() {
        return auctionId;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getBidderUserId() {
        return bidderUserId;
    }

    public int getAmountCoins() {
        return amountCoins;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
