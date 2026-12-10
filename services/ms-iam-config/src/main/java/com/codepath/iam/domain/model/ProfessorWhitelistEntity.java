package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Lista blanca de correos elegibles para registro como PROFESOR (RF-USR-03), con baja logica.
 */
@Entity
@Table(name = "professor_whitelist")
public class ProfessorWhitelistEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "added_by")
    private UUID addedBy;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ProfessorWhitelistEntity() {
    }

    public static ProfessorWhitelistEntity create(String email, UUID addedBy) {
        ProfessorWhitelistEntity entity = new ProfessorWhitelistEntity();
        entity.id = UUID.randomUUID();
        entity.email = email.trim().toLowerCase();
        entity.addedBy = addedBy;
        entity.active = true;
        entity.createdAt = Instant.now();
        return entity;
    }

    public void reactivate(UUID addedBy) {
        this.active = true;
        this.deletedAt = null;
        this.addedBy = addedBy;
    }

    public void deactivate(Instant when) {
        this.active = false;
        this.deletedAt = when;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public UUID getAddedBy() {
        return addedBy;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
