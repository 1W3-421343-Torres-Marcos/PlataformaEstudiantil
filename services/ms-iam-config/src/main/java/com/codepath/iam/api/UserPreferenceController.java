package com.codepath.iam.api;

import com.codepath.iam.domain.service.UserPreferenceService;
import com.codepath.iam.domain.service.UserPreferenceService.UserPreferenceView;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Preferencias personales de idioma y tema visual (RF-CFG-03, RF-NFR-07).
 */
@RestController
@RequestMapping("/api/v1/iam/me/preferences")
public class UserPreferenceController {

    private final UserPreferenceService preferenceService;

    public UserPreferenceController(UserPreferenceService preferenceService) {
        this.preferenceService = preferenceService;
    }

    @GetMapping
    public UserPreferenceView getPreferences(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return preferenceService.getPreferences(actor);
    }

    @PutMapping
    public UserPreferenceView updatePreferences(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody UpdatePreferencesRequest request
    ) {
        return preferenceService.updatePreferences(actor, request.language(), request.theme());
    }

    public record UpdatePreferencesRequest(
            @NotBlank String language,
            @NotBlank String theme
    ) {
    }
}
