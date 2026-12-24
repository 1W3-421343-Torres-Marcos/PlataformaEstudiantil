package com.codepath.academic.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "challenge_submissions")
public class ChallengeSubmissionEntity {

    @Id
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "challenge_id", nullable = false)
    private UUID challengeId;

    @Column(name = "student_user_id", nullable = false)
    private UUID studentUserId;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "submission_type", nullable = false, length = 16)
    private ChallengeCategory submissionType;

    @Column(name = "source_code", columnDefinition = "TEXT")
    private String sourceCode;

    @Column(name = "language_id")
    private Integer languageId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "theoretical_answer", columnDefinition = "jsonb")
    private JsonNode theoreticalAnswer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private SubmissionStatus status;

    @Column(name = "passed_tests", nullable = false)
    private int passedTests;

    @Column(name = "total_tests", nullable = false)
    private int totalTests;

    @Column(name = "execution_time_ms")
    private Integer executionTimeMs;

    @Column(name = "memory_kb")
    private Integer memoryKb;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "feedback_json", columnDefinition = "jsonb", nullable = false)
    private JsonNode feedbackJson;

    @Column(name = "life_lost", nullable = false)
    private boolean lifeLost;

    @Column(name = "exam_id")
    private UUID examId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChallengeSubmissionEntity() {
    }

    public static ChallengeSubmissionEntity createPending(
            UUID courseId,
            UUID challengeId,
            UUID studentUserId,
            int attemptNumber,
            ChallengeCategory submissionType,
            String sourceCode,
            Integer languageId,
            JsonNode theoreticalAnswer,
            JsonNode emptyFeedback,
            Instant now
    ) {
        ChallengeSubmissionEntity entity = new ChallengeSubmissionEntity();
        entity.id = UUID.randomUUID();
        entity.courseId = courseId;
        entity.challengeId = challengeId;
        entity.studentUserId = studentUserId;
        entity.attemptNumber = attemptNumber;
        entity.submissionType = submissionType;
        entity.sourceCode = sourceCode;
        entity.languageId = languageId;
        entity.theoreticalAnswer = theoreticalAnswer;
        entity.status = SubmissionStatus.PENDING;
        entity.passedTests = 0;
        entity.totalTests = 0;
        entity.feedbackJson = emptyFeedback;
        entity.lifeLost = false;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void complete(
            SubmissionStatus status,
            int passedTests,
            int totalTests,
            Integer executionTimeMs,
            Integer memoryKb,
            JsonNode feedbackJson,
            boolean lifeLost
    ) {
        this.status = status;
        this.passedTests = passedTests;
        this.totalTests = totalTests;
        this.executionTimeMs = executionTimeMs;
        this.memoryKb = memoryKb;
        this.feedbackJson = feedbackJson;
        this.lifeLost = lifeLost;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getChallengeId() {
        return challengeId;
    }

    public UUID getStudentUserId() {
        return studentUserId;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public ChallengeCategory getSubmissionType() {
        return submissionType;
    }

    public SubmissionStatus getStatus() {
        return status;
    }

    public int getPassedTests() {
        return passedTests;
    }

    public int getTotalTests() {
        return totalTests;
    }

    public Integer getExecutionTimeMs() {
        return executionTimeMs;
    }

    public Integer getMemoryKb() {
        return memoryKb;
    }

    public JsonNode getFeedbackJson() {
        return feedbackJson;
    }

    public boolean isLifeLost() {
        return lifeLost;
    }

    public UUID getExamId() {
        return examId;
    }

    public void assignExam(UUID examId) {
        this.examId = examId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
