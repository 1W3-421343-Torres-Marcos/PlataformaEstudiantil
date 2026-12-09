package com.codepath.iam.api;

import com.codepath.iam.domain.service.EligibilityAdminService;
import com.codepath.iam.domain.service.EligibilityAdminService.DomainEntryView;
import com.codepath.iam.domain.service.EligibilityAdminService.WhitelistEntryView;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Endpoints exclusivos de ADMIN para gestionar lista blanca de profesores y dominios de alumnos (RF-USR-03).
 */
@RestController
@RequestMapping("/api/v1/iam/admin")
public class EligibilityAdminController {

    private final EligibilityAdminService eligibilityService;

    public EligibilityAdminController(EligibilityAdminService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @GetMapping("/whitelist/professors")
    public List<WhitelistEntryView> listProfessors(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return eligibilityService.listWhitelistedProfessors(actor);
    }

    @PostMapping("/whitelist/professors")
    public ResponseEntity<WhitelistEntryView> addProfessor(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody AddProfessorRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(eligibilityService.addWhitelistedProfessor(actor, request.email()));
    }

    @DeleteMapping("/whitelist/professors/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeProfessor(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID id
    ) {
        eligibilityService.removeWhitelistedProfessor(actor, id);
    }

    @GetMapping("/domains/students")
    public List<DomainEntryView> listStudentDomains(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return eligibilityService.listAllowedStudentDomains(actor);
    }

    @PostMapping("/domains/students")
    public ResponseEntity<DomainEntryView> addStudentDomain(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody AddDomainRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(eligibilityService.addAllowedStudentDomain(actor, request.domain()));
    }

    @DeleteMapping("/domains/students/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeStudentDomain(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID id
    ) {
        eligibilityService.removeAllowedStudentDomain(actor, id);
    }

    public record AddProfessorRequest(@NotBlank @Email String email) {
    }

    public record AddDomainRequest(
            @NotBlank
            @Pattern(regexp = "^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$", message = "Dominio invalido")
            String domain
    ) {
    }
}
