package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "course_student_wallets")
public class CourseStudentWalletEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false)
    private UUID studentUserId;

    @Column(length = 64)
    private String legajo;

    @Column(length = 255)
    private String email;

    @Column(name = "total_xp", nullable = false)
    private int totalXp;

    @Column(name = "available_coins", nullable = false)
    private int availableCoins;

    @Column(name = "blocked_coins", nullable = false)
    private int blockedCoins;

    @Column(name = "current_lives", nullable = false)
    private int currentLives;

    @Column(name = "max_lives", nullable = false)
    private int maxLives;

    @Column(name = "historical_lives_lost", nullable = false)
    private int historicalLivesLost;

    @Column(name = "completed_challenges_count", nullable = false)
    private int completedChallengesCount;

    @Column(name = "badges_count", nullable = false)
    private int badgesCount;

    @Column(name = "recovery_required", nullable = false)
    private boolean recoveryRequired;

    @Column(name = "last_ranking_zone", nullable = false, length = 16)
    private String lastRankingZone;

    @Column(name = "wallet_version", nullable = false)
    private long walletVersion;

    @Column(name = "final_academic_status", length = 32)
    private String finalAcademicStatus;

    @Column(name = "final_status_confirmed_by")
    private UUID finalStatusConfirmedBy;

    @Column(name = "final_status_confirmed_at")
    private Instant finalStatusConfirmedAt;

    @Column(name = "survey_gate_satisfied", nullable = false)
    private boolean surveyGateSatisfied;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseStudentWalletEntity() {
    }

    public static CourseStudentWalletEntity create(
            UUID courseId,
            UUID studentUserId,
            String legajo,
            String email,
            int initialLives,
            int maxLives,
            Instant now
    ) {
        CourseStudentWalletEntity w = new CourseStudentWalletEntity();
        w.id = UUID.randomUUID();
        w.courseId = courseId;
        w.studentUserId = studentUserId;
        w.legajo = legajo;
        w.email = email;
        w.totalXp = 0;
        w.availableCoins = 0;
        w.blockedCoins = 0;
        w.currentLives = initialLives;
        w.maxLives = maxLives;
        w.historicalLivesLost = 0;
        w.completedChallengesCount = 0;
        w.badgesCount = 0;
        w.recoveryRequired = false;
        w.lastRankingZone = "NEUTRAL";
        w.walletVersion = 0L;
        w.surveyGateSatisfied = false;
        w.createdAt = now;
        w.updatedAt = now;
        return w;
    }

    public void enrichIdentity(String legajo, String email, Instant now) {
        if (legajo != null && !legajo.isBlank() && (this.legajo == null || this.legajo.isBlank())) {
            this.legajo = legajo.trim();
        }
        if (email != null && !email.isBlank() && (this.email == null || this.email.isBlank())) {
            this.email = email.trim().toLowerCase();
        }
        this.updatedAt = now;
    }

    public void creditChallengeReward(int xpDelta, int coinsDelta, Instant now) {
        this.totalXp = Math.max(0, this.totalXp + xpDelta);
        this.availableCoins = Math.max(0, this.availableCoins + coinsDelta);
        this.completedChallengesCount++;
        this.walletVersion++;
        this.updatedAt = now;
    }

    public void applyXpAdjustment(int xpDelta, Instant now) {
        this.totalXp = Math.max(0, this.totalXp + xpDelta);
        this.walletVersion++;
        this.updatedAt = now;
    }

    public void creditGuidedTourReward(int xpDelta, int coinsDelta, Instant now) {
        this.totalXp = Math.max(0, this.totalXp + Math.max(0, xpDelta));
        this.availableCoins = Math.max(0, this.availableCoins + Math.max(0, coinsDelta));
        this.walletVersion++;
        this.updatedAt = now;
    }

    public void incrementBadgesCount(Instant now) {
        this.badgesCount++;
        this.updatedAt = now;
    }

    public void debitCoins(int cost, Instant now) {
        this.availableCoins = Math.max(0, this.availableCoins - cost);
        this.walletVersion++;
        this.updatedAt = now;
    }

    public void purchaseExtraLife(int cost, Instant now) {
        this.availableCoins = Math.max(0, this.availableCoins - cost);
        this.currentLives = Math.min(this.maxLives, this.currentLives + 1);
        if (this.currentLives > 0) {
            this.recoveryRequired = false;
        }
        this.walletVersion++;
        this.updatedAt = now;
    }

    public boolean deductLife(Instant now) {
        if (this.currentLives <= 0) {
            return false;
        }
        this.currentLives--;
        this.historicalLivesLost++;
        this.recoveryRequired = (this.currentLives == 0);
        this.walletVersion++;
        this.updatedAt = now;
        return true;
    }

    /**
     * Transicion estricta 0 -> 1 al aprobar el pool de recuperacion.
     * Nunca decrementa historical_lives_lost ni sube por encima de 1 vida.
     */
    public boolean recoverSingleLife(Instant now) {
        if (this.currentLives != 0) {
            return false;
        }
        this.currentLives = 1;
        this.recoveryRequired = false;
        this.walletVersion++;
        this.updatedAt = now;
        return true;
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

    public String getLegajo() {
        return legajo;
    }

    public String getEmail() {
        return email;
    }

    public int getTotalXp() {
        return totalXp;
    }

    public int getAvailableCoins() {
        return availableCoins;
    }

    public int getBlockedCoins() {
        return blockedCoins;
    }

    public int getCurrentLives() {
        return currentLives;
    }

    public int getMaxLives() {
        return maxLives;
    }

    public int getHistoricalLivesLost() {
        return historicalLivesLost;
    }

    public int getCompletedChallengesCount() {
        return completedChallengesCount;
    }

    public int getBadgesCount() {
        return badgesCount;
    }

    public boolean isRecoveryRequired() {
        return recoveryRequired;
    }

    public String getLastRankingZone() {
        return lastRankingZone;
    }

    public void updateLastRankingZone(String zone, Instant now) {
        this.lastRankingZone = zone;
        this.updatedAt = now;
    }

    public void assignFinalAcademicStatus(String status, UUID confirmedBy, Instant confirmedAt) {
        this.finalAcademicStatus = status;
        this.finalStatusConfirmedBy = confirmedBy;
        this.finalStatusConfirmedAt = confirmedAt;
        this.updatedAt = confirmedAt;
    }

    public long getWalletVersion() {
        return walletVersion;
    }

    public String getFinalAcademicStatus() {
        return finalAcademicStatus;
    }

    public UUID getFinalStatusConfirmedBy() {
        return finalStatusConfirmedBy;
    }

    public Instant getFinalStatusConfirmedAt() {
        return finalStatusConfirmedAt;
    }

    public boolean isSurveyGateSatisfied() {
        return surveyGateSatisfied;
    }

    public void markSurveyGateSatisfied(Instant now) {
        this.surveyGateSatisfied = true;
        this.updatedAt = now;
    }

    public void holdCoinsForAuction(int delta, Instant now) {
        if (delta <= 0 || this.availableCoins < delta) {
            throw new IllegalStateException("Saldo disponible insuficiente para bloquear coins en subasta.");
        }
        this.availableCoins -= delta;
        this.blockedCoins += delta;
        this.walletVersion += 1L;
        this.updatedAt = now;
    }

    public void releaseHeldCoins(int amount, Instant now) {
        if (amount <= 0 || this.blockedCoins < amount) {
            throw new IllegalStateException("Saldo bloqueado insuficiente para liberar en subasta.");
        }
        this.blockedCoins -= amount;
        this.availableCoins += amount;
        this.walletVersion += 1L;
        this.updatedAt = now;
    }

    public void captureHeldCoins(int amount, Instant now) {
        if (amount <= 0 || this.blockedCoins < amount) {
            throw new IllegalStateException("Saldo bloqueado insuficiente para capturar en cierre de subasta.");
        }
        this.blockedCoins -= amount;
        this.walletVersion += 1L;
        this.updatedAt = now;
    }

    public void anonymizePii(String anonTag, Instant now) {
        this.legajo = anonTag;
        this.email = anonTag.toLowerCase() + "@anonymized.local";
        this.updatedAt = now;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
