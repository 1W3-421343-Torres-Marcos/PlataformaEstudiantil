package com.codepath.engagement.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "course_engagement_projections")
public class CourseEngagementProjectionEntity {

    @Id
    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "professor_id")
    private UUID professorId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "course_status", nullable = false, length = 24)
    private String courseStatus;

    @Column(name = "grades_confirmed", nullable = false)
    private boolean gradesConfirmed;

    @Column(name = "enrolled_count", nullable = false)
    private int enrolledCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "status_counts_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode statusCountsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "kpi_counters_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode kpiCountersJson;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CourseEngagementProjectionEntity() {
    }

    public static CourseEngagementProjectionEntity createStub(UUID courseId, Instant now) {
        CourseEngagementProjectionEntity entity = new CourseEngagementProjectionEntity();
        entity.courseId = courseId;
        entity.title = "";
        entity.courseStatus = "DRAFT";
        entity.gradesConfirmed = false;
        entity.enrolledCount = 0;
        entity.statusCountsJson = JsonNodeFactory.instance.objectNode();
        entity.kpiCountersJson = JsonNodeFactory.instance.objectNode();
        entity.updatedAt = now;
        return entity;
    }

    public void applyCourseDetails(UUID professorId, String title, String status, Instant now) {
        if (professorId != null) {
            this.professorId = professorId;
        }
        if (title != null && !title.isBlank()) {
            this.title = title.trim();
        }
        if (status != null && !status.isBlank()) {
            this.courseStatus = status.trim().toUpperCase();
        }
        this.updatedAt = now;
    }

    public void markGradesConfirmed(JsonNode statusCounts, int totalStudents, Instant confirmedAt, Instant now) {
        this.gradesConfirmed = true;
        if (statusCounts != null) {
            this.statusCountsJson = statusCounts;
        }
        if (totalStudents > this.enrolledCount) {
            this.enrolledCount = totalStudents;
        }
        this.closedAt = confirmedAt != null ? confirmedAt : now;
        this.updatedAt = now;
    }

    public void markArchived(Instant archivedAt, Instant now) {
        this.courseStatus = "ARCHIVED";
        this.archivedAt = archivedAt != null ? archivedAt : now;
        if (this.closedAt == null) {
            this.closedAt = this.archivedAt;
        }
        this.updatedAt = now;
    }

    public void setEnrolledCount(int enrolledCount, Instant now) {
        this.enrolledCount = Math.max(0, enrolledCount);
        this.updatedAt = now;
    }

    public void setKpiCountersJson(JsonNode kpiCountersJson, Instant now) {
        if (kpiCountersJson != null) {
            this.kpiCountersJson = kpiCountersJson;
        }
        this.updatedAt = now;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getProfessorId() {
        return professorId;
    }

    public String getTitle() {
        return title;
    }

    public String getCourseStatus() {
        return courseStatus;
    }

    public boolean isGradesConfirmed() {
        return gradesConfirmed;
    }

    public int getEnrolledCount() {
        return enrolledCount;
    }

    public JsonNode getStatusCountsJson() {
        return statusCountsJson;
    }

    public JsonNode getKpiCountersJson() {
        return kpiCountersJson;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
