package com.codepath.iam.bootstrap;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.domain.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.UUID;

/**
 * Siembra el ADMIN inicial desde variables de entorno cuando no hay ningun ADMIN activo (RF-USR-02).
 */
@Component
@ConditionalOnProperty(name = "app.bootstrap.initial-admin.enabled", havingValue = "true", matchIfMissing = true)
public class InitialAdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialAdminSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final String username;
    private final String email;
    private final String rawPassword;
    private final boolean breakGlassMode;

    public InitialAdminSeeder(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService,
            @Value("${app.bootstrap.initial-admin.username:admin}") String username,
            @Value("${app.bootstrap.initial-admin.email:admin@codepath.local}") String email,
            @Value("${app.bootstrap.initial-admin.password:}") String rawPassword,
            @Value("${codepath.break-glass.enabled:false}") boolean breakGlassMode
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.username = username;
        this.email = email;
        this.rawPassword = rawPassword;
        this.breakGlassMode = breakGlassMode;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (breakGlassMode) {
            return;
        }
        if (userRepository.countByRoleAndActiveTrue(Role.ADMIN) > 0) {
            return;
        }
        if (!StringUtils.hasText(rawPassword)) {
            throw new IllegalStateException(
                    "No existen ADMIN activos y INITIAL_ADMIN_PASSWORD no esta configurado en el entorno.");
        }

        UserEntity initialAdmin = UserEntity.createActiveUser(
                UUID.randomUUID(),
                username.trim(),
                email.trim().toLowerCase(),
                passwordEncoder.encode(rawPassword),
                Role.ADMIN,
                "Administrador",
                "Inicial",
                null,
                true
        );
        userRepository.save(initialAdmin);

        auditService.recordInCurrentTransaction(
                initialAdmin.getId(),
                Role.ADMIN.name(),
                "INITIAL_ADMIN_BOOTSTRAPPED",
                "USER",
                initialAdmin.getId().toString(),
                Map.of("username", initialAdmin.getUsername(), "mustChangePassword", true)
        );
        log.info("ADMIN inicial creado con cambio obligatorio de password en primer login: {}", initialAdmin.getUsername());
    }
}
