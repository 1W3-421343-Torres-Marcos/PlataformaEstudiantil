package com.codepath.iam.api;

import com.codepath.iam.domain.service.ProfileService;
import com.codepath.iam.domain.service.ProfileService.UserProfileView;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Endpoints autenticados de perfil, onboarding GitHub/avatar y visibilidad entre roles (RF-USR-06..08).
 */
@RestController
@RequestMapping("/api/v1/iam")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/me")
    public UserProfileView getMyProfile(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return profileService.getOwnProfile(actor);
    }

    @PatchMapping("/me/onboarding")
    public UserProfileView completeOnboarding(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody OnboardingRequest request
    ) {
        return profileService.completeFirstLoginOnboarding(actor, request.githubUsername(), request.avatarId());
    }

    @GetMapping("/users/{targetUserId}")
    public UserProfileView getUserById(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID targetUserId
    ) {
        return profileService.getUserProfileWithVisibility(actor, targetUserId);
    }

    public record OnboardingRequest(
            @NotBlank
            @Pattern(
                    regexp = "^[a-zA-Z0-9](?:[a-zA-Z0-9]|-(?=[a-zA-Z0-9])){0,38}$",
                    message = "Handle de GitHub invalido"
            )
            String githubUsername,
            @NotBlank @Size(max = 64) String avatarId
    ) {
    }
}
