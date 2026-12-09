package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.TermsAcceptanceEntity;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.model.UserStatus;
import com.codepath.iam.domain.repository.TermsAcceptanceRepository;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.security.JwtIssuerService;
import com.codepath.iam.security.TotpSecretCryptoService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Flujo de autenticacion propio: password + 2FA TOTP obligatorio (anti-replay) + cambio inicial + T&C 4 puntos -> JWT RS256.
 */
@Service
public class AuthService {

    public static final String TERMS_VERSION = "2026-F1-v1";
    public static final List<String> TERMS_POINTS = List.of(
            "ACADEMIC_RETENTION_NO_DELETION_ON_REQUEST",
            "SOCIAL_CHAT_PURGE_WITH_REPORT_EXCEPTION",
            "ANONYMOUS_SURVEYS_STRUCTURAL",
            "LLM_PROVIDERS_IN_USE"
    );

    private static final String CHALLENGE_PREFIX = "iam:auth:challenge:";
    private static final String ONBOARDING_PREFIX = "iam:auth:onboarding:";
    private static final String TOTP_REPLAY_PREFIX = "iam:totp:used:";
    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    private static final Duration ONBOARDING_TTL = Duration.ofMinutes(10);
    private static final Duration TOTP_REPLAY_TTL = Duration.ofSeconds(90);

    private final UserRepository userRepository;
    private final TermsAcceptanceRepository termsAcceptanceRepository;
    private final PasswordEncoder passwordEncoder;
    private final TotpService totpService;
    private final TotpSecretCryptoService totpCrypto;
    private final JwtIssuerService jwtIssuerService;
    private final StringRedisTemplate redisTemplate;
    private final AuditService auditService;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            UserRepository userRepository,
            TermsAcceptanceRepository termsAcceptanceRepository,
            PasswordEncoder passwordEncoder,
            TotpService totpService,
            TotpSecretCryptoService totpCrypto,
            JwtIssuerService jwtIssuerService,
            StringRedisTemplate redisTemplate,
            AuditService auditService,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.termsAcceptanceRepository = termsAcceptanceRepository;
        this.passwordEncoder = passwordEncoder;
        this.totpService = totpService;
        this.totpCrypto = totpCrypto;
        this.jwtIssuerService = jwtIssuerService;
        this.redisTemplate = redisTemplate;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public LoginChallengeResponse login(String usernameOrEmail, String password) {
        String identifier = usernameOrEmail.trim();
        UserEntity user = userRepository.findByUsernameIgnoreCase(identifier)
                .or(() -> userRepository.findByEmailIgnoreCase(identifier.toLowerCase()))
                .orElseThrow(() -> DomainException.forbidden("INVALID_CREDENTIALS", "Credenciales invalidas."));

        if (!user.isActive() || user.getStatus() != UserStatus.ACTIVE) {
            throw DomainException.forbidden("ACCOUNT_NOT_ACTIVE", "La cuenta no se encuentra activa.");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            auditService.recordIndependent(
                    user.getId(),
                    user.getRole().name(),
                    "LOGIN_FAILED_PASSWORD",
                    "USER",
                    user.getId().toString(),
                    Map.of()
            );
            throw DomainException.forbidden("INVALID_CREDENTIALS", "Credenciales invalidas.");
        }

        String challengeToken = generateOpaqueToken();
        redisTemplate.opsForValue().set(CHALLENGE_PREFIX + sha256Hex(challengeToken), user.getId().toString(), CHALLENGE_TTL);

        if (!user.isTotpEnabled()) {
            String plainSecret = totpService.generateBase32Secret();
            user.assignEncryptedTotpSecret(totpCrypto.encrypt(plainSecret), false);
            userRepository.save(user);
            String otpauthUri = totpService.buildOtpAuthUri("CodePath", user.getUsername(), plainSecret);
            return new LoginChallengeResponse("TOTP_SETUP_REQUIRED", challengeToken, otpauthUri, plainSecret);
        }

        return new LoginChallengeResponse("TOTP_REQUIRED", challengeToken, null, null);
    }

    @Transactional
    public AuthStepResponse verifyTotp(String challengeToken, String totpCode) {
        String challengeKey = CHALLENGE_PREFIX + sha256Hex(challengeToken.trim());
        String userIdRaw = redisTemplate.opsForValue().get(challengeKey);
        if (!StringUtils.hasText(userIdRaw)) {
            throw DomainException.forbidden("INVALID_OR_EXPIRED_CHALLENGE", "Desafio 2FA invalido o expirado.");
        }

        UserEntity user = userRepository.findById(UUID.fromString(userIdRaw))
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));
        if (!StringUtils.hasText(user.getTotpSecretEncrypted())) {
            throw DomainException.badRequest("TOTP_NOT_INITIALIZED", "El secreto 2FA no fue inicializado.");
        }

        String plainSecret = totpCrypto.decrypt(user.getTotpSecretEncrypted());
        OptionalLong matchedStep = totpService.verifyCodeAndReturnStep(plainSecret, totpCode);
        if (matchedStep.isEmpty()) {
            auditService.recordIndependent(
                    user.getId(),
                    user.getRole().name(),
                    "TOTP_VERIFICATION_FAILED",
                    "USER",
                    user.getId().toString(),
                    Map.of()
            );
            throw DomainException.forbidden("INVALID_TOTP_CODE", "Codigo 2FA TOTP invalido.");
        }

        String replayKey = TOTP_REPLAY_PREFIX + user.getId() + ":" + matchedStep.getAsLong();
        Boolean firstUse = redisTemplate.opsForValue().setIfAbsent(replayKey, "1", TOTP_REPLAY_TTL);
        if (!Boolean.TRUE.equals(firstUse)) {
            throw DomainException.forbidden("TOTP_CODE_ALREADY_USED", "El codigo 2FA ya fue utilizado en esta ventana.");
        }

        redisTemplate.delete(challengeKey);
        if (!user.isTotpEnabled()) {
            user.assignEncryptedTotpSecret(user.getTotpSecretEncrypted(), true);
            userRepository.save(user);
            auditService.recordInCurrentTransaction(
                    user.getId(),
                    user.getRole().name(),
                    "TOTP_ENABLED",
                    "USER",
                    user.getId().toString(),
                    Map.of()
            );
        }

        return advanceOnboardingOrIssueToken(user);
    }

    @Transactional
    public AuthStepResponse changeRequiredPassword(String onboardingToken, String newPassword) {
        String tokenKey = ONBOARDING_PREFIX + sha256Hex(onboardingToken.trim());
        String userIdRaw = redisTemplate.opsForValue().get(tokenKey);
        if (!StringUtils.hasText(userIdRaw)) {
            throw DomainException.forbidden("INVALID_OR_EXPIRED_ONBOARDING_TOKEN", "Token de onboarding invalido o expirado.");
        }

        UserEntity user = userRepository.findById(UUID.fromString(userIdRaw))
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));
        if (!user.isMustChangePassword()) {
            throw DomainException.badRequest("PASSWORD_CHANGE_NOT_REQUIRED", "El usuario no requiere cambio forzado.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw DomainException.badRequest("PASSWORD_MUST_DIFFER", "La nueva contrasena debe ser distinta a la actual.");
        }

        user.changePassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        redisTemplate.delete(tokenKey);

        auditService.recordInCurrentTransaction(
                user.getId(),
                user.getRole().name(),
                "INITIAL_PASSWORD_CHANGED",
                "USER",
                user.getId().toString(),
                Map.of()
        );

        return advanceOnboardingOrIssueToken(user);
    }

    @Transactional
    public AuthStepResponse acceptTerms(String onboardingToken, TermsAcceptanceCommand command) {
        if (!command.acceptAcademicRetention()
                || !command.acceptSocialChatPurge()
                || !command.acceptAnonymousSurveys()
                || !command.acceptLlmProviders()) {
            throw DomainException.badRequest("TERMS_ALL_FOUR_POINTS_REQUIRED",
                    "Debe aceptar explicitamente los 4 puntos de Terminos y Condiciones.");
        }

        String tokenKey = ONBOARDING_PREFIX + sha256Hex(onboardingToken.trim());
        String userIdRaw = redisTemplate.opsForValue().getAndDelete(tokenKey);
        if (!StringUtils.hasText(userIdRaw)) {
            throw DomainException.forbidden("INVALID_OR_EXPIRED_ONBOARDING_TOKEN", "Token de onboarding invalido o expirado.");
        }

        UserEntity user = userRepository.findById(UUID.fromString(userIdRaw))
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));
        if (user.isMustChangePassword()) {
            throw DomainException.conflict("PASSWORD_CHANGE_REQUIRED", "Debe cambiar la password inicial antes de aceptar T&C.");
        }

        Instant now = clock.instant();
        Map<String, Boolean> acceptedPoints = Map.of(
                TERMS_POINTS.get(0), true,
                TERMS_POINTS.get(1), true,
                TERMS_POINTS.get(2), true,
                TERMS_POINTS.get(3), true
        );
        termsAcceptanceRepository.save(TermsAcceptanceEntity.create(user.getId(), TERMS_VERSION, acceptedPoints, now));
        user.recordTermsAcceptance(TERMS_VERSION, now);
        userRepository.save(user);

        auditService.recordInCurrentTransaction(
                user.getId(),
                user.getRole().name(),
                "TERMS_ACCEPTED",
                "USER",
                user.getId().toString(),
                Map.of("termsVersion", TERMS_VERSION)
        );

        return issueAuthenticatedResponse(user);
    }

    private AuthStepResponse advanceOnboardingOrIssueToken(UserEntity user) {
        if (user.isMustChangePassword()) {
            String token = generateOpaqueToken();
            redisTemplate.opsForValue().set(ONBOARDING_PREFIX + sha256Hex(token), user.getId().toString(), ONBOARDING_TTL);
            return new AuthStepResponse(
                    "PASSWORD_CHANGE_REQUIRED",
                    token,
                    null,
                    List.of(),
                    null,
                    0,
                    user.getRole().name(),
                    user.isFirstLoginCompleted()
            );
        }
        if (user.getTermsAcceptedAt() == null) {
            String token = generateOpaqueToken();
            redisTemplate.opsForValue().set(ONBOARDING_PREFIX + sha256Hex(token), user.getId().toString(), ONBOARDING_TTL);
            return new AuthStepResponse(
                    "TERMS_ACCEPTANCE_REQUIRED",
                    token,
                    TERMS_VERSION,
                    TERMS_POINTS,
                    null,
                    0,
                    user.getRole().name(),
                    user.isFirstLoginCompleted()
            );
        }
        return issueAuthenticatedResponse(user);
    }

    private AuthStepResponse issueAuthenticatedResponse(UserEntity user) {
        JwtIssuerService.IssuedToken issued = jwtIssuerService.issueAccessToken(user);
        auditService.recordInCurrentTransaction(
                user.getId(),
                user.getRole().name(),
                "USER_LOGIN_SUCCEEDED",
                "USER",
                user.getId().toString(),
                Map.of("role", user.getRole().name())
        );
        return new AuthStepResponse(
                "AUTHENTICATED",
                null,
                user.getTermsVersion(),
                List.of(),
                issued.accessToken(),
                issued.expiresInSeconds(),
                user.getRole().name(),
                user.isFirstLoginCompleted()
        );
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

    public record LoginChallengeResponse(
            String nextStep,
            String challengeToken,
            String otpauthUri,
            String manualSecret
    ) {
    }

    public record TermsAcceptanceCommand(
            boolean acceptAcademicRetention,
            boolean acceptSocialChatPurge,
            boolean acceptAnonymousSurveys,
            boolean acceptLlmProviders
    ) {
    }

    public record AuthStepResponse(
            String status,
            String onboardingToken,
            String termsVersion,
            List<String> termsPoints,
            String accessToken,
            long expiresInSeconds,
            String role,
            boolean firstLoginCompleted
    ) {
    }
}
