package com.codepath.iam.api;

import com.codepath.iam.domain.service.AdminGovernanceService;
import com.codepath.iam.domain.service.AdminGovernanceService.AdminSummary;
import com.codepath.iam.domain.service.AdminGovernanceService.CreateAdminCommand;
import com.codepath.iam.domain.service.AdminGovernanceService.DeactivateAdminCommand;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Endpoints de salud interna y gobierno exclusivo del rol ADMIN (RF-ROL-01..05).
 */
@RestController
@RequestMapping("/api/v1/iam")
public class AdminGovernanceController {

    private final AdminGovernanceService governanceService;

    public AdminGovernanceController(AdminGovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "ms-iam-config");
    }

    @GetMapping("/admin/admins")
    public List<AdminSummary> listAdmins(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return governanceService.listActiveAdmins(actor);
    }

    @PostMapping("/admin/admins")
    public ResponseEntity<AdminSummary> createAdmin(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody CreateAdminRequest request
    ) {
        AdminSummary created = governanceService.createAdmin(
                actor,
                new CreateAdminCommand(
                        request.username(),
                        request.email(),
                        request.firstName(),
                        request.lastName(),
                        request.legajo(),
                        request.temporaryPassword()
                )
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/admin/admins/{targetUserId}/deactivate")
    public AdminSummary deactivateAdmin(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID targetUserId,
            @Valid @RequestBody DeactivateAdminRequest request
    ) {
        return governanceService.deactivateAdmin(
                actor,
                targetUserId,
                new DeactivateAdminCommand(
                        request.currentPassword(),
                        request.totpCode(),
                        request.confirmTargetUsername()
                )
        );
    }

    public record CreateAdminRequest(
            @NotBlank @Size(min = 3, max = 64) String username,
            @NotBlank @Email String email,
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @Size(max = 64) String legajo,
            @NotBlank @Size(min = 10, max = 128) String temporaryPassword
    ) {
    }

    public record DeactivateAdminRequest(
            @NotBlank String currentPassword,
            @NotBlank String totpCode,
            @NotBlank String confirmTargetUsername
    ) {
    }
}
