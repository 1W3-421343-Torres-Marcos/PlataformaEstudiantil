package com.codepath.gamification.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_ledger")
public class WalletLedgerEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false, updatable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false, updatable = false)
    private UUID studentUserId;

    @Column(name = "source_event_id", nullable = false, updatable = false)
    private UUID sourceEventId;

    @Column(name = "entry_type", nullable = false, updatable = false, length = 64)
    private String entryType;

    @Column(name = "xp_delta", nullable = false, updatable = false)
    private int xpDelta;

    @Column(name = "coins_delta", nullable = false, updatable = false)
    private int coinsDelta;

    @Column(name = "blocked_coins_delta", nullable = false, updatable = false)
    private int blockedCoinsDelta;

    @Column(name = "xp_balance_after", nullable = false, updatable = false)
    private int xpBalanceAfter;

    @Column(name = "coins_balance_after", nullable = false, updatable = false)
    private int coinsBalanceAfter;

    @Column(name = "reference_id", updatable = false)
    private UUID referenceId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", columnDefinition = "jsonb", nullable = false, updatable = false)
    private JsonNode metadataJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WalletLedgerEntity() {
    }

    public static WalletLedgerEntity append(
            UUID courseId,
            UUID studentUserId,
            UUID sourceEventId,
            String entryType,
            int xpDelta,
            int coinsDelta,
            int blockedCoinsDelta,
            int xpBalanceAfter,
            int coinsBalanceAfter,
            UUID referenceId,
            JsonNode metadataJson,
            Instant now
    ) {
        WalletLedgerEntity e = new WalletLedgerEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.studentUserId = studentUserId;
        e.sourceEventId = sourceEventId;
        e.entryType = entryType;
        e.xpDelta = xpDelta;
        e.coinsDelta = coinsDelta;
        e.blockedCoinsDelta = blockedCoinsDelta;
        e.xpBalanceAfter = xpBalanceAfter;
        e.coinsBalanceAfter = coinsBalanceAfter;
        e.referenceId = referenceId;
        e.metadataJson = metadataJson;
        e.createdAt = now;
        return e;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getStudentUserId() {
        return studentUserId;
    }

    public UUID getSourceEventId() {
        return sourceEventId;
    }

    public String getEntryType() {
        return entryType;
    }

    public int getXpDelta() {
        return xpDelta;
    }

    public int getCoinsDelta() {
        return coinsDelta;
    }

    public int getBlockedCoinsDelta() {
        return blockedCoinsDelta;
    }

    public int getXpBalanceAfter() {
        return xpBalanceAfter;
    }

    public int getCoinsBalanceAfter() {
        return coinsBalanceAfter;
    }

    public UUID getReferenceId() {
        return referenceId;
    }

    public JsonNode getMetadataJson() {
        return metadataJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
