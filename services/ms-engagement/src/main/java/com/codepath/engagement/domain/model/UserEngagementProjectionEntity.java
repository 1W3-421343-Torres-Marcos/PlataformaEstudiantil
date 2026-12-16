package com.codepath.engagement.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_engagement_projections")
public class UserEngagementProjectionEntity {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(length = 128)
    private String username;

    @Column(length = 255)
    private String email;

    @Column(length = 32)
    private String role;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserEngagementProjectionEntity() {
    }

    public static UserEngagementProjectionEntity create(
            UUID userId,
            String username,
            String email,
            String role,
            Instant registeredAt,
            Instant now
    ) {
        UserEngagementProjectionEntity e = new UserEngagementProjectionEntity();
        e.userId = userId;
        e.username = username;
        e.email = email;
        e.role = role;
        e.registeredAt = registeredAt;
        e.updatedAt = now;
        return e;
    }

    public void updateProfile(String username, String email, String role, Instant registeredAt, Instant now) {
        if (username != null && !username.isBlank()) {
            this.username = username.trim();
        }
        if (email != null && !email.isBlank()) {
            this.email = email.trim().toLowerCase();
        }
        if (role != null && !role.isBlank()) {
            this.role = role.trim().toUpperCase();
        }
        if (registeredAt != null && (this.registeredAt == null || registeredAt.isBefore(this.registeredAt))) {
            this.registeredAt = registeredAt;
        }
        this.updatedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
