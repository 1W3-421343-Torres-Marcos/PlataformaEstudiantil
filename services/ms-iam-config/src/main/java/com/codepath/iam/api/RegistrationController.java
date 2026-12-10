package com.codepath.iam.api;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.service.RegistrationService;
import com.codepath.iam.domain.service.RegistrationService.ActivationResult;
import com.codepath.iam.domain.service.RegistrationService.RegisterCommand;
import com.codepath.iam.domain.service.RegistrationService.RegistrationResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints publicos de registro en 2 pasos (elegibilidad + verificacion de email).
 */
@RestController
@RequestMapping("/api/v1/iam/register")
public class RegistrationController {

    private final RegistrationService registrationService;

    public RegistrationController(RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping
    public ResponseEntity<RegistrationResult> register(@Valid @RequestBody RegisterRequest request) {
        RegistrationResult result = registrationService.register(new RegisterCommand(
                request.firstName(),
                request.lastName(),
                request.legajo(),
                request.email(),
                request.username(),
                request.password(),
                request.role()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @PostMapping("/activate")
    public ActivationResult activate(@Valid @RequestBody ActivateRequest request) {
        return registrationService.activate(request.token());
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Size(max = 64) String legajo,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 3, max = 64) String username,
            @NotBlank @Size(min = 10, max = 128) String password,
            @NotNull Role role
    ) {
    }

    public record ActivateRequest(@NotBlank String token) {
    }
}
