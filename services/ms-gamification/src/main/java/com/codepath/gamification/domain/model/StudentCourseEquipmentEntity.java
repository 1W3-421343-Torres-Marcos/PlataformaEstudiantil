package com.codepath.gamification.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "student_course_equipment")
public class StudentCourseEquipmentEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "student_user_id", nullable = false)
    private UUID studentUserId;

    @Column(name = "equipment_type", nullable = false, length = 32)
    private String equipmentType;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "purchased_ledger_id")
    private UUID purchasedLedgerId;

    @Column(name = "equipped_at")
    private Instant equippedAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "consumed_challenge_id")
    private UUID consumedChallengeId;

    @Column(name = "consumed_event_id")
    private UUID consumedEventId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StudentCourseEquipmentEntity() {
    }

    public static StudentCourseEquipmentEntity createShield(
            UUID courseId,
            UUID studentUserId,
            UUID purchasedLedgerId,
            boolean equipped,
            Instant now
    ) {
        StudentCourseEquipmentEntity e = new StudentCourseEquipmentEntity();
        e.id = UUID.randomUUID();
        e.courseId = courseId;
        e.studentUserId = studentUserId;
        e.equipmentType = "LIFE_SHIELD";
        e.status = equipped ? "EQUIPPED" : "OWNED";
        e.purchasedLedgerId = purchasedLedgerId;
        e.equippedAt = equipped ? now : null;
        e.createdAt = now;
        return e;
    }

    public void equip(Instant now) {
        this.status = "EQUIPPED";
        this.equippedAt = now;
    }

    public void consume(UUID challengeId, UUID eventId, Instant now) {
        this.status = "CONSUMED";
        this.consumedChallengeId = challengeId;
        this.consumedEventId = eventId;
        this.consumedAt = now;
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

    public String getEquipmentType() {
        return equipmentType;
    }

    public String getStatus() {
        return status;
    }

    public UUID getPurchasedLedgerId() {
        return purchasedLedgerId;
    }

    public Instant getEquippedAt() {
        return equippedAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public UUID getConsumedChallengeId() {
        return consumedChallengeId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
