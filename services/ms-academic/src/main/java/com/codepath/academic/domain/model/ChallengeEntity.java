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
@Table(name = "challenges")
public class ChallengeEntity {

    @Id
    private UUID id;

    @Column(name = "author_user_id", nullable = false)
    private UUID authorUserId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "statement_md", nullable = false, columnDefinition = "TEXT")
    private String statementMd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ChallengeCategory category;

    @Column(nullable = false, length = 32)
    private String subtype;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ChallengeDifficulty difficulty;

    @Column(nullable = false)
    private boolean mandatory;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries;

    @Column(name = "language_id")
    private Integer languageId;

    @Column(name = "starter_code", columnDefinition = "TEXT")
    private String starterCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "theoretical_config", columnDefinition = "jsonb", nullable = false)
    private JsonNode theoreticalConfig;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "test_cases", columnDefinition = "jsonb", nullable = false)
    private JsonNode testCases;

    @Column(name = "is_life_recovery_pool", nullable = false)
    private boolean lifeRecoveryPool;

    @Column(name = "is_llm_generated", nullable = false)
    private boolean llmGenerated;

    @Column(name = "owner_student_user_id")
    private UUID ownerStudentUserId;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChallengeEntity() {
    }

    public static ChallengeEntity create(
            UUID authorUserId,
            String title,
            String statementMd,
            ChallengeCategory category,
            String subtype,
            ChallengeDifficulty difficulty,
            boolean mandatory,
            int maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool,
            Instant now
    ) {
        ChallengeEntity entity = new ChallengeEntity();
        entity.id = UUID.randomUUID();
        entity.authorUserId = authorUserId;
        entity.title = title.trim();
        entity.statementMd = statementMd;
        entity.category = category;
        entity.subtype = subtype.trim().toUpperCase();
        entity.difficulty = difficulty;
        entity.mandatory = mandatory;
        entity.maxRetries = maxRetries;
        entity.languageId = languageId;
        entity.starterCode = starterCode;
        entity.theoreticalConfig = theoreticalConfig;
        entity.testCases = testCases;
        entity.lifeRecoveryPool = lifeRecoveryPool;
        entity.llmGenerated = false;
        entity.active = true;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    public static ChallengeEntity createLlmGenerated(
            UUID ownerStudentUserId,
            String title,
            String statementMd,
            ChallengeDifficulty difficulty,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            Instant now
    ) {
        ChallengeEntity entity = create(
                ownerStudentUserId,
                title,
                statementMd,
                ChallengeCategory.PRACTICAL,
                "CODING",
                difficulty,
                false,
                999,
                languageId,
                starterCode,
                theoreticalConfig,
                testCases,
                false,
                now
        );
        entity.llmGenerated = true;
        entity.ownerStudentUserId = ownerStudentUserId;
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

    public void update(
            String title,
            String statementMd,
            ChallengeDifficulty difficulty,
            boolean mandatory,
            int maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool
    ) {
        this.title = title.trim();
        this.statementMd = statementMd;
        this.difficulty = difficulty;
        this.mandatory = mandatory;
        this.maxRetries = maxRetries;
        this.languageId = languageId;
        this.starterCode = starterCode;
        this.theoreticalConfig = theoreticalConfig;
        this.testCases = testCases;
        this.lifeRecoveryPool = lifeRecoveryPool;
    }

    public void deactivate(Instant when) {
        this.active = false;
        this.deletedAt = when;
    }

    public UUID getId() {
        return id;
    }

    public UUID getAuthorUserId() {
        return authorUserId;
    }

    public String getTitle() {
        return title;
    }

    public String getStatementMd() {
        return statementMd;
    }

    public ChallengeCategory getCategory() {
        return category;
    }

    public String getSubtype() {
        return subtype;
    }

    public ChallengeDifficulty getDifficulty() {
        return difficulty;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public Integer getLanguageId() {
        return languageId;
    }

    public String getStarterCode() {
        return starterCode;
    }

    public JsonNode getTheoreticalConfig() {
        return theoreticalConfig;
    }

    public JsonNode getTestCases() {
        return testCases;
    }

    public boolean isLifeRecoveryPool() {
        return lifeRecoveryPool;
    }

    public boolean isLlmGenerated() {
        return llmGenerated;
    }

    public UUID getOwnerStudentUserId() {
        return ownerStudentUserId;
    }

    public boolean isActive() {
        return active;
    }
}
