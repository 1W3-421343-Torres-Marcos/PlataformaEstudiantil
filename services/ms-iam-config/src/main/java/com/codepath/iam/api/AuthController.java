package com.codepath.iam.api;

import com.codepath.iam.domain.service.AuthService;
import com.codepath.iam.domain.service.AuthService.AuthStepResponse;
import com.codepath.iam.domain.service.AuthService.LoginChallengeResponse;
import com.codepath.iam.domain.service.AuthService.TermsAcceptanceCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints publicos pre-JWT protegidos por challenges/tokens temporales en Redis (RF-NFR-02, RF-NFR-09).
 */
@RestController
@RequestMapping("/api/v1/iam/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public LoginChallengeResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.identifier(), request.password());
    }

    @PostMapping("/totp/verify")
    public AuthStepResponse verifyTotp(@Valid @RequestBody TotpVerifyRequest request) {
        return authService.verifyTotp(request.challengeToken(), request.code());
    }

    @PostMapping("/password/change-required")
    public AuthStepResponse changeRequiredPassword(@Valid @RequestBody ChangeRequiredPasswordRequest request) {
        return authService.changeRequiredPassword(request.onboardingToken(), request.newPassword());
    }

    @PostMapping("/terms/accept")
    public AuthStepResponse acceptTerms(@Valid @RequestBody AcceptTermsRequest request) {
        return authService.acceptTerms(
                request.onboardingToken(),
                new TermsAcceptanceCommand(
                        request.acceptAcademicRetention(),
                        request.acceptSocialChatPurge(),
                        request.acceptAnonymousSurveys(),
                        request.acceptLlmProviders()
                )
        );
    }

    public record LoginRequest(
            @NotBlank String identifier,
            @NotBlank String password
    ) {
    }

    public record TotpVerifyRequest(
            @NotBlank String challengeToken,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "El codigo TOTP debe tener 6 digitos") String code
    ) {
    }

    public record ChangeRequiredPasswordRequest(
            @NotBlank String onboardingToken,
            @NotBlank @Size(min = 10, max = 128) String newPassword
    ) {
    }

    public record AcceptTermsRequest(
            @NotBlank String onboardingToken,
            boolean acceptAcademicRetention,
            boolean acceptSocialChatPurge,
            boolean acceptAnonymousSurveys,
            boolean acceptLlmProviders
    ) {
    }
}
