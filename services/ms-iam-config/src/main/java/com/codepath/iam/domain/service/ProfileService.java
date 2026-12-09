package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Gestiona perfil propio, onboarding de primer login (GitHub + avatar) y visibilidad estricta entre roles (RF-USR-06..08).
 */
@Service
public class ProfileService {

    private final UserRepository userRepository;
    private final AuditService auditService;

    public ProfileService(UserRepository userRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public UserProfileView getOwnProfile(AuthenticatedUser actor) {
        UserEntity user = userRepository.findById(actor.userId())
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));
        return UserProfileView.from(user);
    }

    @Transactional
    public UserProfileView completeFirstLoginOnboarding(
            AuthenticatedUser actor,
            String githubUsername,
            String avatarId
    ) {
        UserEntity user = userRepository.findById(actor.userId())
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));

        String normalizedGithub = githubUsername.trim();
        String normalizedAvatar = avatarId.trim();
        user.completeFirstLoginOnboarding(normalizedGithub, normalizedAvatar);
        userRepository.save(user);

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "FIRST_LOGIN_ONBOARDING_COMPLETED",
                "USER",
                actor.userId().toString(),
                Map.of("githubUsername", normalizedGithub, "avatarId", normalizedAvatar)
        );
        return UserProfileView.from(user);
    }

    @Transactional(readOnly = true)
    public UserProfileView getUserProfileWithVisibility(AuthenticatedUser actor, UUID targetUserId) {
        if (actor.role() != Role.ADMIN && !actor.userId().equals(targetUserId)) {
            throw DomainException.forbidden("USER_VISIBILITY_FORBIDDEN",
                    "Acceso denegado: solo puede consultar su propio perfil en IAM.");
        }
        UserEntity target = userRepository.findById(targetUserId)
                .orElseThrow(() -> DomainException.notFound("USER_NOT_FOUND", "Usuario no encontrado."));
        return UserProfileView.from(target);
    }

    public record UserProfileView(
            UUID id,
            String username,
            String email,
            String firstName,
            String lastName,
            String legajo,
            Role role,
            String githubUsername,
            String avatarId,
            boolean firstLoginCompleted,
            boolean totpEnabled
    ) {
        public static UserProfileView from(UserEntity user) {
            return new UserProfileView(
                    user.getId(),
                    user.getUsername(),
                    user.getEmail(),
                    user.getFirstName(),
                    user.getLastName(),
                    user.getLegajo(),
                    user.getRole(),
                    user.getGithubUsername(),
                    user.getAvatarId(),
                    user.isFirstLoginCompleted(),
                    user.isTotpEnabled()
            );
        }
    }
}
