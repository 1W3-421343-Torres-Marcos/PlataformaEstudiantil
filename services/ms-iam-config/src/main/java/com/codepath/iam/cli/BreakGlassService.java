package com.codepath.iam.cli;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.domain.service.AuditService;
import com.codepath.iam.messaging.IamEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

/**
 * Logica de recuperacion de emergencia break-glass (RF-ROL-06).
 * Solo invocable desde CLI server-side fuera de API HTTP y UI.
 */
@Service
public class BreakGlassService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final IamEventPublisher eventPublisher;
    private final String expectedBreakGlassSecret;

    public BreakGlassService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService,
            IamEventPublisher eventPublisher,
            @Value("${app.security.break-glass-secret:}") String expectedBreakGlassSecret
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.expectedBreakGlassSecret = expectedBreakGlassSecret;
    }

    @Transactional
    public UserEntity executeRecovery(String providedSecret, String targetUsername, String newTemporaryPassword) {
        if (!StringUtils.hasText(expectedBreakGlassSecret)) {
            throw new IllegalStateException("BREAK_GLASS_SECRET no esta configurado en el servidor.");
        }
        if (!StringUtils.hasText(providedSecret) || !MessageDigest.isEqual(
                expectedBreakGlassSecret.getBytes(StandardCharsets.UTF_8),
                providedSecret.getBytes(StandardCharsets.UTF_8))) {
            auditService.recordIndependent(
                    null,
                    "SYSTEM_CLI",
                    "BREAK_GLASS_FAILED",
                    "USER",
                    targetUsername,
                    Map.of("reason", "INVALID_BREAK_GLASS_SECRET")
            );
            throw new SecurityException("Secreto de instalacion break-glass invalido.");
        }
        if (!StringUtils.hasText(targetUsername) || !StringUtils.hasText(newTemporaryPassword)) {
            throw new IllegalArgumentException("Se requieren username objetivo y nueva password temporal.");
        }

        String normalizedUsername = targetUsername.trim();
        String encodedHash = passwordEncoder.encode(newTemporaryPassword);

        UserEntity admin = userRepository.findByUsernameIgnoreCase(normalizedUsername)
                .map(existing -> {
                    if (existing.getRole() != Role.ADMIN) {
                        throw new IllegalStateException("La cuenta objetivo no posee rol ADMIN.");
                    }
                    existing.reactivateWithTemporaryPassword(encodedHash);
                    return existing;
                })
                .orElseGet(() -> UserEntity.createActiveUser(
                        UUID.randomUUID(),
                        normalizedUsername,
                        normalizedUsername.toLowerCase() + "@breakglass.local",
                        encodedHash,
                        Role.ADMIN,
                        "BreakGlass",
                        "Recovery",
                        null,
                        true
                ));

        userRepository.save(admin);

        auditService.recordInCurrentTransaction(
                admin.getId(),
                "SYSTEM_CLI",
                "BREAK_GLASS_EXECUTED",
                "USER",
                admin.getId().toString(),
                Map.of(
                        "targetUsername", admin.getUsername(),
                        "mustChangePassword", true,
                        "channel", "SERVER_SIDE_CLI"
                )
        );

        eventPublisher.publishAdminSecurityAlert(
                "BREAK_GLASS_EXECUTED",
                admin.getId(),
                admin.getUsername(),
                "Recuperacion de emergencia break-glass ejecutada por CLI server-side"
        );

        return admin;
    }
}
