package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Registro inmutable de aceptacion de Terminos y Condiciones de 4 puntos (RF-NFR-09).
 */
@Entity
@Table(name = "terms_acceptances")
public class TermsAcceptanceEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "terms_version", nullable = false, length = 32)
    private String termsVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "accepted_points", columnDefinition = "jsonb", nullable = false)
    private Map<String, Boolean> acceptedPoints;

    @Column(name = "accepted_at", nullable = false, updatable = false)
    private Instant acceptedAt;

    protected TermsAcceptanceEntity() {
    }

    public static TermsAcceptanceEntity create(
            UUID userId,
            String termsVersion,
            Map<String, Boolean> acceptedPoints,
            Instant acceptedAt
    ) {
        TermsAcceptanceEntity entity = new TermsAcceptanceEntity();
        entity.id = UUID.randomUUID();
        entity.userId = userId;
        entity.termsVersion = termsVersion;
        entity.acceptedPoints = Map.copyOf(acceptedPoints);
        entity.acceptedAt = acceptedAt;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getTermsVersion() {
        return termsVersion;
    }

    public Map<String, Boolean> getAcceptedPoints() {
        return acceptedPoints;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }
}
