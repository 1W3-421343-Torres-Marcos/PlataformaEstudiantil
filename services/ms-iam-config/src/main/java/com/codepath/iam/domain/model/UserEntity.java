package com.codepath.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Entidad de usuario persistida en db_iam con baja logica (RF-NFR-01).
 */
@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String username;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private UserStatus status;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(unique = true, length = 64)
    private String legajo;

    @Column(name = "totp_secret_encrypted")
    private String totpSecretEncrypted;

    @Column(name = "totp_enabled", nullable = false)
    private boolean totpEnabled;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "terms_version", length = 32)
    private String termsVersion;

    @Column(name = "github_username", length = 100)
    private String githubUsername;

    @Column(name = "avatar_id", length = 64)
    private String avatarId;

    @Column(name = "first_login_completed", nullable = false)
    private boolean firstLoginCompleted;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserEntity() {
    }

    public static UserEntity createActiveUser(
            UUID id,
            String username,
            String email,
            String passwordHash,
            Role role,
            String firstName,
            String lastName,
            String legajo,
            boolean mustChangePassword
    ) {
        UserEntity user = new UserEntity();
        user.id = id;
        user.username = username;
        user.email = email;
        user.passwordHash = passwordHash;
        user.role = role;
        user.status = UserStatus.ACTIVE;
        user.firstName = firstName;
        user.lastName = lastName;
        user.legajo = legajo;
        user.totpEnabled = false;
        user.mustChangePassword = mustChangePassword;
        user.firstLoginCompleted = false;
        user.active = true;
        return user;
    }

    public static UserEntity createPendingUser(
            UUID id,
            String username,
            String email,
            String passwordHash,
            Role role,
            String firstName,
            String lastName,
            String legajo
    ) {
        UserEntity user = new UserEntity();
        user.id = id;
        user.username = username;
        user.email = email;
        user.passwordHash = passwordHash;
        user.role = role;
        user.status = UserStatus.PENDING_ACTIVATION;
        user.firstName = firstName;
        user.lastName = lastName;
        user.legajo = legajo;
        user.totpEnabled = false;
        user.mustChangePassword = false;
        user.firstLoginCompleted = false;
        user.active = false;
        return user;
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

    public void deactivate(Instant when) {
        this.active = false;
        this.status = UserStatus.DEACTIVATED;
        this.deletedAt = when;
    }

    public void reactivateWithTemporaryPassword(String newPasswordHash) {
        this.active = true;
        this.status = UserStatus.ACTIVE;
        this.deletedAt = null;
        this.passwordHash = newPasswordHash;
        this.mustChangePassword = true;
    }

    public void assignEncryptedTotpSecret(String encryptedSecret, boolean enabled) {
        this.totpSecretEncrypted = encryptedSecret;
        this.totpEnabled = enabled;
    }

    public void activateAccount() {
        this.status = UserStatus.ACTIVE;
        this.active = true;
    }

    public void changePassword(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
        this.mustChangePassword = false;
    }

    public void recordTermsAcceptance(String version, Instant acceptedAt) {
        this.termsVersion = version;
        this.termsAcceptedAt = acceptedAt;
    }

    public void completeFirstLoginOnboarding(String githubUsername, String avatarId) {
        this.githubUsername = githubUsername;
        this.avatarId = avatarId;
        this.firstLoginCompleted = true;
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getLegajo() {
        return legajo;
    }

    public String getTotpSecretEncrypted() {
        return totpSecretEncrypted;
    }

    public boolean isTotpEnabled() {
        return totpEnabled;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getTermsAcceptedAt() {
        return termsAcceptedAt;
    }

    public String getTermsVersion() {
        return termsVersion;
    }

    public String getGithubUsername() {
        return githubUsername;
    }

    public String getAvatarId() {
        return avatarId;
    }

    public boolean isFirstLoginCompleted() {
        return firstLoginCompleted;
    }
}
