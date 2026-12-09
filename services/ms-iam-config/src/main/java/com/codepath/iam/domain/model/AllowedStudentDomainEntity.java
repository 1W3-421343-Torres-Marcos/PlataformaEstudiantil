package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Dominios universitarios habilitados para auto-registro de ALUMNO (RF-USR-03), con baja logica.
 */
@Entity
@Table(name = "allowed_student_domains")
public class AllowedStudentDomainEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 128)
    private String domain;

    @Column(name = "added_by")
    private UUID addedBy;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AllowedStudentDomainEntity() {
    }

    public static AllowedStudentDomainEntity create(String domain, UUID addedBy) {
        AllowedStudentDomainEntity entity = new AllowedStudentDomainEntity();
        entity.id = UUID.randomUUID();
        entity.domain = domain.trim().toLowerCase();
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

    public String getDomain() {
        return domain;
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
