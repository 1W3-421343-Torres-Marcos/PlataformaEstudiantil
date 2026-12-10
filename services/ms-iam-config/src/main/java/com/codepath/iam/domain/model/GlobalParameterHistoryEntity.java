package com.codepath.iam.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Historial inmutable de cambios de parametros PAR-* con marca effective_from hacia adelante (sin recalculo retroactivo).
 */
@Entity
@Table(name = "global_parameter_history")
public class GlobalParameterHistoryEntity {

    @Id
    private UUID id;

    @Column(name = "parameter_code", nullable = false, length = 16)
    private String parameterCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_value_json", columnDefinition = "jsonb", nullable = false)
    private JsonNode previousValueJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_value_json", columnDefinition = "jsonb", nullable = false)
    private JsonNode newValueJson;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(nullable = false)
    private int version;

    protected GlobalParameterHistoryEntity() {
    }

    public static GlobalParameterHistoryEntity record(
            String parameterCode,
            JsonNode previousValue,
            JsonNode newValue,
            Instant effectiveFrom,
            UUID updatedBy,
            int version
    ) {
        GlobalParameterHistoryEntity entity = new GlobalParameterHistoryEntity();
        entity.id = UUID.randomUUID();
        entity.parameterCode = parameterCode;
        entity.previousValueJson = previousValue;
        entity.newValueJson = newValue;
        entity.effectiveFrom = effectiveFrom;
        entity.updatedBy = updatedBy;
        entity.version = version;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public String getParameterCode() {
        return parameterCode;
    }

    public JsonNode getPreviousValueJson() {
        return previousValueJson;
    }

    public JsonNode getNewValueJson() {
        return newValueJson;
    }

    public Instant getEffectiveFrom() {
        return effectiveFrom;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public int getVersion() {
        return version;
    }
}
