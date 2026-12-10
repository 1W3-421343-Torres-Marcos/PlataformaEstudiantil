package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.TotpSecretCryptoService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gobierno exclusivo del rol ADMIN: alta controlada, bloqueo de ultimo ADMIN y baja logica reforzada (RF-ROL-01..05).
 */
@Service
public class AdminGovernanceService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TotpService totpService;
    private final TotpSecretCryptoService totpCrypto;
    private final AuditService auditService;
    private final Clock clock;

    public AdminGovernanceService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            TotpService totpService,
            TotpSecretCryptoService totpCrypto,
            AuditService auditService,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.totpService = totpService;
        this.totpCrypto = totpCrypto;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AdminSummary> listActiveAdmins(AuthenticatedUser actor) {
        requireAdmin(actor);
        return userRepository.findByRoleAndActiveTrueOrderByCreatedAtAsc(Role.ADMIN).stream()
                .map(AdminSummary::from)
                .toList();
    }

    @Transactional
    public AdminSummary createAdmin(AuthenticatedUser actor, CreateAdminCommand command) {
        requireAdmin(actor);
        String username = command.username().trim();
        String email = command.email().trim().toLowerCase();

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw DomainException.conflict("USERNAME_ALREADY_EXISTS", "El nombre de usuario ya existe.");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw DomainException.conflict("EMAIL_ALREADY_EXISTS", "El email ya se encuentra registrado.");
        }

        UserEntity created = UserEntity.createActiveUser(
                UUID.randomUUID(),
                username,
                email,
                passwordEncoder.encode(command.temporaryPassword()),
                Role.ADMIN,
                command.firstName().trim(),
                command.lastName().trim(),
                StringUtils.hasText(command.legajo()) ? command.legajo().trim() : null,
                true
        );
        userRepository.save(created);

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "ADMIN_CREATED",
                "USER",
                created.getId().toString(),
                Map.of("targetUsername", created.getUsername(), "targetEmail", created.getEmail())
        );

        return AdminSummary.from(created);
    }

    @Transactional
    public AdminSummary deactivateAdmin(AuthenticatedUser actor, UUID targetUserId, DeactivateAdminCommand command) {
        requireAdmin(actor);

        if (actor.userId().equals(targetUserId)) {
            auditService.recordIndependent(
                    actor.userId(),
                    actor.role().name(),
                    "ADMIN_SELF_DELETION_BLOCKED",
                    "USER",
                    targetUserId.toString(),
                    Map.of()
            );
            throw DomainException.forbidden("SELF_DELETION_FORBIDDEN", "Un ADMIN no puede auto-eliminarse.");
        }

        // Bloqueo pesimista transaccional (SELECT ... FOR UPDATE) para impedir concurrencia que deje 0 ADMIN activos.
        List<UserEntity> activeAdmins = userRepository.findActiveAdminsForUpdate();
        UserEntity actorEntity = activeAdmins.stream()
                .filter(u -> u.getId().equals(actor.userId()))
                .findFirst()
                .orElseThrow(() -> DomainException.forbidden("ACTOR_NOT_ACTIVE_ADMIN", "El actor no es un ADMIN activo."));

        UserEntity targetEntity = activeAdmins.stream()
                .filter(u -> u.getId().equals(targetUserId))
                .findFirst()
                .orElseThrow(() -> DomainException.notFound("TARGET_ADMIN_NOT_FOUND", "ADMIN objetivo no encontrado o ya inactivo."));

        if (activeAdmins.size() <= 1) {
            auditService.recordIndependent(
                    actor.userId(),
                    actor.role().name(),
                    "LAST_ADMIN_DELETION_BLOCKED",
                    "USER",
                    targetUserId.toString(),
                    Map.of("activeAdminsCount", activeAdmins.size())
            );
            throw DomainException.conflict("LAST_ADMIN_PROTECTED", "No se puede desactivar al ultimo ADMIN activo.");
        }

        boolean passwordOk = StringUtils.hasText(command.currentPassword())
                && passwordEncoder.matches(command.currentPassword(), actorEntity.getPasswordHash());
        boolean totpOk = actorEntity.isTotpEnabled()
                && StringUtils.hasText(actorEntity.getTotpSecretEncrypted())
                && totpService.verifyCode(totpCrypto.decrypt(actorEntity.getTotpSecretEncrypted()), command.totpCode());
        boolean usernameOk = StringUtils.hasText(command.confirmTargetUsername())
                && targetEntity.getUsername().equals(command.confirmTargetUsername().trim());

        if (!passwordOk || !totpOk || !usernameOk) {
            auditService.recordIndependent(
                    actor.userId(),
                    actor.role().name(),
                    "ADMIN_DEACTIVATION_REJECTED",
                    "USER",
                    targetUserId.toString(),
                    Map.of(
                            "passwordOk", passwordOk,
                            "totpOk", totpOk,
                            "usernameOk", usernameOk
                    )
            );
            throw DomainException.forbidden(
                    "REINFORCED_CONFIRMATION_FAILED",
                    "Confirmacion reforzada invalida: se requiere password actual, codigo 2FA TOTP y username exacto."
            );
        }

        Instant now = clock.instant();
        targetEntity.deactivate(now);
        userRepository.save(targetEntity);

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "ADMIN_DEACTIVATED",
                "USER",
                targetEntity.getId().toString(),
                Map.of("targetUsername", targetEntity.getUsername(), "deletedAt", now.toString())
        );

        return AdminSummary.from(targetEntity);
    }

    private void requireAdmin(AuthenticatedUser actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Operacion restringida exclusivamente al rol ADMIN.");
        }
    }

    public record CreateAdminCommand(
            String username,
            String email,
            String firstName,
            String lastName,
            String legajo,
            String temporaryPassword
    ) {
    }

    public record DeactivateAdminCommand(
            String currentPassword,
            String totpCode,
            String confirmTargetUsername
    ) {
    }

    public record AdminSummary(
            UUID id,
            String username,
            String email,
            String firstName,
            String lastName,
            Role role,
            boolean active,
            boolean mustChangePassword,
            Instant deletedAt
    ) {
        public static AdminSummary from(UserEntity entity) {
            return new AdminSummary(
                    entity.getId(),
                    entity.getUsername(),
                    entity.getEmail(),
                    entity.getFirstName(),
                    entity.getLastName(),
                    entity.getRole(),
                    entity.isActive(),
                    entity.isMustChangePassword(),
                    entity.getDeletedAt()
            );
        }
    }
}
