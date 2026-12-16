package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.model.UserStatus;
import com.codepath.iam.domain.repository.AllowedStudentDomainRepository;
import com.codepath.iam.domain.repository.ProfessorWhitelistRepository;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.infrastructure.mail.ActivationMailSender;
import com.codepath.iam.messaging.IamEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/**
 * Alta en 2 pasos secuenciales obligatorios: elegibilidad + verificacion de posesion por email (RF-USR-01..05).
 */
@Service
public class RegistrationService {

    private static final String REDIS_ACTIVATION_PREFIX = "iam:activation:";
    private static final Duration ACTIVATION_TTL = Duration.ofHours(24);

    private final UserRepository userRepository;
    private final ProfessorWhitelistRepository professorWhitelistRepository;
    private final AllowedStudentDomainRepository allowedStudentDomainRepository;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;
    private final ActivationMailSender mailSender;
    private final IamEventPublisher eventPublisher;
    private final AuditService auditService;
    private final String frontendBaseUrl;
    private final SecureRandom secureRandom = new SecureRandom();

    public RegistrationService(
            UserRepository userRepository,
            ProfessorWhitelistRepository professorWhitelistRepository,
            AllowedStudentDomainRepository allowedStudentDomainRepository,
            PasswordEncoder passwordEncoder,
            StringRedisTemplate redisTemplate,
            ActivationMailSender mailSender,
            IamEventPublisher eventPublisher,
            AuditService auditService,
            @Value("${app.mail.frontend-base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        this.userRepository = userRepository;
        this.professorWhitelistRepository = professorWhitelistRepository;
        this.allowedStudentDomainRepository = allowedStudentDomainRepository;
        this.passwordEncoder = passwordEncoder;
        this.redisTemplate = redisTemplate;
        this.mailSender = mailSender;
        this.eventPublisher = eventPublisher;
        this.auditService = auditService;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    @Transactional
    public RegistrationResult register(RegisterCommand command) {
        if (command.role() == Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_SELF_REGISTRATION_FORBIDDEN",
                    "El rol ADMIN solo puede ser dado de alta por otro ADMIN.");
        }

        String normalizedEmail = command.email().trim().toLowerCase();
        String normalizedUsername = command.username().trim();
        String normalizedLegajo = command.legajo().trim();

        validateEligibility(command.role(), normalizedEmail);

        if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw DomainException.conflict("USERNAME_ALREADY_EXISTS", "El nombre de usuario ya existe.");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw DomainException.conflict("EMAIL_ALREADY_EXISTS", "El correo ya se encuentra registrado.");
        }
        if (userRepository.existsByLegajoIgnoreCase(normalizedLegajo)) {
            throw DomainException.conflict("LEGAJO_ALREADY_EXISTS", "El legajo ya se encuentra registrado.");
        }

        UserEntity user = UserEntity.createPendingUser(
                UUID.randomUUID(),
                normalizedUsername,
                normalizedEmail,
                passwordEncoder.encode(command.password()),
                command.role(),
                command.firstName().trim(),
                command.lastName().trim(),
                normalizedLegajo
        );
        userRepository.save(user);

        String rawToken = generateOpaqueToken();
        String tokenHash = sha256Hex(rawToken);
        redisTemplate.opsForValue().set(REDIS_ACTIVATION_PREFIX + tokenHash, user.getId().toString(), ACTIVATION_TTL);

        String activationUrl = frontendBaseUrl + "/auth/activate?token=" + rawToken;
        auditService.recordInCurrentTransaction(
                user.getId(),
                user.getRole().name(),
                "USER_REGISTRATION_REQUESTED",
                "USER",
                user.getId().toString(),
                Map.of("role", user.getRole().name(), "legajo", user.getLegajo())
        );

        eventPublisher.publishUserActivationRequested(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getRole().name(),
                activationUrl
        );
        mailSender.sendActivationEmail(user.getEmail(), user.getFirstName(), activationUrl);

        return new RegistrationResult(user.getId(), user.getStatus(), user.getEmail());
    }

    @Transactional
    public ActivationResult activate(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            throw DomainException.badRequest("INVALID_ACTIVATION_TOKEN", "Token de activacion requerido.");
        }
        String tokenHash = sha256Hex(rawToken.trim());
        String userIdRaw = redisTemplate.opsForValue().getAndDelete(REDIS_ACTIVATION_PREFIX + tokenHash);
        if (!StringUtils.hasText(userIdRaw)) {
            throw DomainException.badRequest("INVALID_OR_EXPIRED_ACTIVATION_TOKEN",
                    "El enlace de activacion es invalido, expiro o ya fue utilizado.");
        }

        UUID userId = UUID.fromString(userIdRaw);
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));
        if (user.getStatus() != UserStatus.PENDING_ACTIVATION) {
            throw DomainException.conflict("ACCOUNT_ALREADY_PROCESSED", "La cuenta no esta pendiente de activacion.");
        }

        user.activateAccount();
        userRepository.save(user);

        auditService.recordInCurrentTransaction(
                user.getId(),
                user.getRole().name(),
                "USER_ACTIVATED",
                "USER",
                user.getId().toString(),
                Map.of("username", user.getUsername())
        );

        eventPublisher.publishUserActivated(
                user.getId(), user.getUsername(), user.getEmail(), user.getRole().name(), user.getLegajo());
        eventPublisher.publishUserRegistered(
                user.getId(), user.getUsername(), user.getEmail(), user.getRole().name(), user.getLegajo());

        return new ActivationResult(user.getId(), user.getUsername(), user.getStatus());
    }

    private void validateEligibility(Role role, String email) {
        if (role == Role.PROFESOR) {
            if (!professorWhitelistRepository.existsByEmailIgnoreCaseAndActiveTrue(email)) {
                throw DomainException.forbidden("PROFESSOR_NOT_WHITELISTED",
                        "El correo no esta autorizado en la lista blanca de profesores.");
            }
            return;
        }
        if (role == Role.ALUMNO) {
            int atIndex = email.lastIndexOf('@');
            String domain = atIndex > 0 ? email.substring(atIndex + 1) : "";
            if (!StringUtils.hasText(domain) || !allowedStudentDomainRepository.existsByDomainIgnoreCaseAndActiveTrue(domain)) {
                throw DomainException.forbidden("STUDENT_DOMAIN_NOT_ALLOWED",
                        "El dominio universitario del correo no esta habilitado para alumnos.");
            }
        }
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    public record RegisterCommand(
            String firstName,
            String lastName,
            String legajo,
            String email,
            String username,
            String password,
            Role role
    ) {
    }

    public record RegistrationResult(UUID userId, UserStatus status, String email) {
    }

    public record ActivationResult(UUID userId, String username, UserStatus status) {
    }
}
