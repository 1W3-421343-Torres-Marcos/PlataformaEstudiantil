package com.codepath.iam.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Parametro global PAR-01..18 administrado exclusivamente por ADMIN con vigencia hacia adelante (RF-CFG-01..06).
 */
@Entity
@Table(name = "global_parameters")
public class GlobalParameterEntity {

    @Id
    @Column(length = 16)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "value_type", nullable = false, length = 32)
    private String valueType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "value_json", columnDefinition = "jsonb", nullable = false)
    private JsonNode valueJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "default_value_json", columnDefinition = "jsonb", nullable = false)
    private JsonNode defaultValueJson;

    @Version
    @Column(nullable = false)
    private int version;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GlobalParameterEntity() {
    }

    public void applyUpdate(JsonNode newValue, UUID actorUserId, Instant when) {
        this.valueJson = newValue;
        this.updatedBy = actorUserId;
        this.updatedAt = when;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getValueType() {
        return valueType;
    }

    public JsonNode getValueJson() {
        return valueJson;
    }

    public JsonNode getDefaultValueJson() {
        return defaultValueJson;
    }

    public int getVersion() {
        return version;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
