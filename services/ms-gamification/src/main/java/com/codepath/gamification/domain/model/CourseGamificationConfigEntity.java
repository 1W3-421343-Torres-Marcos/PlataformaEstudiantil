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
@Table(name = "course_gamification_configs")
public class CourseGamificationConfigEntity {

    @Id
    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "professor_id")
    private UUID professorId;

    @Column(name = "course_title", nullable = false, length = 255)
    private String courseTitle;

    @Column(name = "course_status", nullable = false, length = 24)
    private String courseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_level_thresholds_json", columnDefinition = "jsonb")
    private JsonNode customLevelThresholdsJson;

    @Column(name = "grades_confirmed", nullable = false)
    private boolean gradesConfirmed;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseGamificationConfigEntity() {
    }

    public static CourseGamificationConfigEntity createStub(UUID courseId, Instant now) {
        CourseGamificationConfigEntity entity = new CourseGamificationConfigEntity();
        entity.courseId = courseId;
        entity.courseTitle = "";
        entity.courseStatus = "DRAFT";
        entity.gradesConfirmed = false;
        entity.updatedAt = now;
        return entity;
    }

    public void applyCourseDetails(UUID professorId, String title, String status, Instant now) {
        if (professorId != null) {
            this.professorId = professorId;
        }
        if (title != null && !title.isBlank()) {
            this.courseTitle = title.trim();
        }
        if (status != null && !status.isBlank()) {
            this.courseStatus = status.trim().toUpperCase();
        }
        this.updatedAt = now;
    }

    public void updateStatus(String status, Instant now) {
        if (status != null && !status.isBlank()) {
            this.courseStatus = status.trim().toUpperCase();
            this.updatedAt = now;
        }
    }

    public void updateCustomLevelThresholds(JsonNode thresholdsJson, Instant now) {
        this.customLevelThresholdsJson = thresholdsJson;
        this.updatedAt = now;
    }

    public void markGradesConfirmed(UUID confirmedBy, Instant confirmedAt) {
        this.gradesConfirmed = true;
        this.confirmedBy = confirmedBy;
        this.confirmedAt = confirmedAt;
        this.updatedAt = confirmedAt;
    }

    public void invalidateGradesConfirmation(Instant now) {
        this.gradesConfirmed = false;
        this.updatedAt = now;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getProfessorId() {
        return professorId;
    }

    public String getCourseTitle() {
        return courseTitle;
    }

    public String getCourseStatus() {
        return courseStatus;
    }

    public JsonNode getCustomLevelThresholdsJson() {
        return customLevelThresholdsJson;
    }

    public boolean isGradesConfirmed() {
        return gradesConfirmed;
    }

    public UUID getConfirmedBy() {
        return confirmedBy;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
