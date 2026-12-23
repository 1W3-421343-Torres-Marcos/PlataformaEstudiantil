package com.codepath.academic.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_guided_tour_progress")
public class UserGuidedTourProgressEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "user_role", nullable = false, length = 24)
    private String userRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private GuidedTourStatus status;

    @Column(name = "general_completed_at")
    private Instant generalCompletedAt;

    @Column(name = "role_tour_completed_at")
    private Instant roleTourCompletedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "role_exercise_payload_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode roleExercisePayloadJson;

    @Column(name = "reward_course_id")
    private UUID rewardCourseId;

    @Column(name = "reward_event_id")
    private UUID rewardEventId;

    @Column(name = "reward_granted_at")
    private Instant rewardGrantedAt;

    @Column(name = "redemption_tour_completed_at")
    private Instant redemptionTourCompletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserGuidedTourProgressEntity() {
    }

    public static UserGuidedTourProgressEntity create(UUID userId, String userRole, JsonNode initialExercise, Instant now) {
        UserGuidedTourProgressEntity e = new UserGuidedTourProgressEntity();
        e.userId = userId;
        e.userRole = userRole;
        e.status = GuidedTourStatus.NOT_STARTED;
        e.roleExercisePayloadJson = initialExercise != null ? initialExercise : JsonNodeFactory.instance.objectNode();
        e.createdAt = now;
        e.updatedAt = now;
        return e;
    }

    public void markGeneralCompleted(Instant now) {
        if (this.generalCompletedAt == null) {
            this.generalCompletedAt = now;
        }
        if (this.status == GuidedTourStatus.NOT_STARTED) {
            this.status = GuidedTourStatus.GENERAL_DONE;
        }
        this.updatedAt = now;
    }

    public void updateRoleExercisePayload(JsonNode payload, Instant now) {
        this.roleExercisePayloadJson = payload;
        this.updatedAt = now;
    }

    public void markRoleCompletedWithoutReward(Instant now) {
        if (this.roleTourCompletedAt == null) {
            this.roleTourCompletedAt = now;
        }
        this.status = GuidedTourStatus.COMPLETED;
        this.updatedAt = now;
    }

    public void markRoleCompletedAwaitingCourse(Instant now) {
        if (this.roleTourCompletedAt == null) {
            this.roleTourCompletedAt = now;
        }
        if (this.status == GuidedTourStatus.NOT_STARTED || this.status == GuidedTourStatus.GENERAL_DONE) {
            this.status = GuidedTourStatus.ROLE_DONE_AWAITING_REWARD_COURSE;
        }
        this.updatedAt = now;
    }

    public void markRewardGranted(UUID courseId, UUID rewardEventId, Instant now) {
        if (this.roleTourCompletedAt == null) {
            this.roleTourCompletedAt = now;
        }
        this.rewardCourseId = courseId;
        this.rewardEventId = rewardEventId;
        this.rewardGrantedAt = now;
        this.status = GuidedTourStatus.AWAITING_REDEMPTION_TOUR;
        this.updatedAt = now;
    }

    public void markRedemptionTourCompleted(Instant now) {
        if (this.redemptionTourCompletedAt == null) {
            this.redemptionTourCompletedAt = now;
        }
        this.status = GuidedTourStatus.COMPLETED;
        this.updatedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getUserRole() {
        return userRole;
    }

    public GuidedTourStatus getStatus() {
        return status;
    }

    public Instant getGeneralCompletedAt() {
        return generalCompletedAt;
    }

    public Instant getRoleTourCompletedAt() {
        return roleTourCompletedAt;
    }

    public JsonNode getRoleExercisePayloadJson() {
        return roleExercisePayloadJson;
    }

    public UUID getRewardCourseId() {
        return rewardCourseId;
    }

    public UUID getRewardEventId() {
        return rewardEventId;
    }

    public Instant getRewardGrantedAt() {
        return rewardGrantedAt;
    }

    public Instant getRedemptionTourCompletedAt() {
        return redemptionTourCompletedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
