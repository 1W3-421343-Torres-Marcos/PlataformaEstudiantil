package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Preferencias de idioma e interfaz por usuario en db_iam (RF-CFG-03, RF-NFR-07).
 */
@Entity
@Table(name = "user_preferences")
public class UserPreferenceEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false, length = 10)
    private String language;

    @Column(nullable = false, length = 16)
    private String theme;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserPreferenceEntity() {
    }

    public static UserPreferenceEntity create(UUID userId, String language, String theme, Instant now) {
        UserPreferenceEntity entity = new UserPreferenceEntity();
        entity.userId = userId;
        entity.language = language;
        entity.theme = theme;
        entity.updatedAt = now;
        return entity;
    }

    public void update(String language, String theme, Instant now) {
        this.language = language;
        this.theme = theme;
        this.updatedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getLanguage() {
        return language;
    }

    public String getTheme() {
        return theme;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
