package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.AllowedStudentDomainEntity;
import com.codepath.iam.domain.model.ProfessorWhitelistEntity;
import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.repository.AllowedStudentDomainRepository;
import com.codepath.iam.domain.repository.ProfessorWhitelistRepository;
import com.codepath.iam.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Administracion de lista blanca de profesores y dominios universitarios permitidos por ADMIN (RF-USR-03).
 */
@Service
public class EligibilityAdminService {

    private final ProfessorWhitelistRepository professorWhitelistRepository;
    private final AllowedStudentDomainRepository allowedStudentDomainRepository;
    private final AuditService auditService;
    private final Clock clock;

    public EligibilityAdminService(
            ProfessorWhitelistRepository professorWhitelistRepository,
            AllowedStudentDomainRepository allowedStudentDomainRepository,
            AuditService auditService,
            Clock clock
    ) {
        this.professorWhitelistRepository = professorWhitelistRepository;
        this.allowedStudentDomainRepository = allowedStudentDomainRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<WhitelistEntryView> listWhitelistedProfessors(AuthenticatedUser actor) {
        requireAdmin(actor);
        return professorWhitelistRepository.findByActiveTrueOrderByCreatedAtDesc().stream()
                .map(e -> new WhitelistEntryView(e.getId(), e.getEmail(), e.getCreatedAt()))
                .toList();
    }

    @Transactional
    public WhitelistEntryView addWhitelistedProfessor(AuthenticatedUser actor, String email) {
        requireAdmin(actor);
        String normalized = email.trim().toLowerCase();
        ProfessorWhitelistEntity entity = professorWhitelistRepository.findByEmailIgnoreCase(normalized)
                .map(existing -> {
                    existing.reactivate(actor.userId());
                    return existing;
                })
                .orElseGet(() -> ProfessorWhitelistEntity.create(normalized, actor.userId()));
        professorWhitelistRepository.save(entity);

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "PROFESSOR_WHITELIST_ADDED",
                "PROFESSOR_WHITELIST",
                entity.getId().toString(),
                Map.of("email", normalized)
        );
        return new WhitelistEntryView(entity.getId(), entity.getEmail(), entity.getCreatedAt());
    }

    @Transactional
    public void removeWhitelistedProfessor(AuthenticatedUser actor, UUID id) {
        requireAdmin(actor);
        ProfessorWhitelistEntity entity = professorWhitelistRepository.findById(id)
                .orElseThrow(() -> DomainException.notFound("WHITELIST_ENTRY_NOT_FOUND", "Entrada no encontrada."));
        entity.deactivate(clock.instant());
        professorWhitelistRepository.save(entity);
        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "PROFESSOR_WHITELIST_REMOVED",
                "PROFESSOR_WHITELIST",
                entity.getId().toString(),
                Map.of("email", entity.getEmail())
        );
    }

    @Transactional(readOnly = true)
    public List<DomainEntryView> listAllowedStudentDomains(AuthenticatedUser actor) {
        requireAdmin(actor);
        return allowedStudentDomainRepository.findByActiveTrueOrderByDomainAsc().stream()
                .map(e -> new DomainEntryView(e.getId(), e.getDomain(), e.getCreatedAt()))
                .toList();
    }

    @Transactional
    public DomainEntryView addAllowedStudentDomain(AuthenticatedUser actor, String domain) {
        requireAdmin(actor);
        String normalized = domain.trim().toLowerCase();
        AllowedStudentDomainEntity entity = allowedStudentDomainRepository.findByDomainIgnoreCase(normalized)
                .map(existing -> {
                    existing.reactivate(actor.userId());
                    return existing;
                })
                .orElseGet(() -> AllowedStudentDomainEntity.create(normalized, actor.userId()));
        allowedStudentDomainRepository.save(entity);

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "STUDENT_DOMAIN_ADDED",
                "ALLOWED_STUDENT_DOMAIN",
                entity.getId().toString(),
                Map.of("domain", normalized)
        );
        return new DomainEntryView(entity.getId(), entity.getDomain(), entity.getCreatedAt());
    }

    @Transactional
    public void removeAllowedStudentDomain(AuthenticatedUser actor, UUID id) {
        requireAdmin(actor);
        AllowedStudentDomainEntity entity = allowedStudentDomainRepository.findById(id)
                .orElseThrow(() -> DomainException.notFound("STUDENT_DOMAIN_NOT_FOUND", "Dominio no encontrado."));
        entity.deactivate(clock.instant());
        allowedStudentDomainRepository.save(entity);
        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "STUDENT_DOMAIN_REMOVED",
                "ALLOWED_STUDENT_DOMAIN",
                entity.getId().toString(),
                Map.of("domain", entity.getDomain())
        );
    }

    private void requireAdmin(AuthenticatedUser actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Operacion restringida exclusivamente al rol ADMIN.");
        }
    }

    public record WhitelistEntryView(UUID id, String email, java.time.Instant createdAt) {
    }

    public record DomainEntryView(UUID id, String domain, java.time.Instant createdAt) {
    }
}
