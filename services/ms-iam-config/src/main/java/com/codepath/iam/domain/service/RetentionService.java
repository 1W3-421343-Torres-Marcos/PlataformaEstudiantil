package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.CourseRetentionRecordEntity;
import com.codepath.iam.domain.model.RetentionTombstoneEntity;
import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.repository.CourseRetentionRecordRepository;
import com.codepath.iam.domain.repository.GlobalParameterRepository;
import com.codepath.iam.domain.repository.RetentionTombstoneRepository;
import com.codepath.iam.messaging.IamEventPublisher;
import com.codepath.iam.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Politica de retencion 5 anios (PAR-16), preaviso PAR-17 (90 dias),
 * preservacion ante silencio y anonimizacion explicita ADMIN con tombstones
 * anti-resurreccion (RF-NFR-01, RF-NFR-10).
 */
@Service
public class RetentionService {

    private final CourseRetentionRecordRepository recordRepository;
    private final RetentionTombstoneRepository tombstoneRepository;
    private final GlobalParameterRepository parameterRepository;
    private final IamEventPublisher eventPublisher;

    public RetentionService(
            CourseRetentionRecordRepository recordRepository,
            RetentionTombstoneRepository tombstoneRepository,
            GlobalParameterRepository parameterRepository,
            IamEventPublisher eventPublisher
    ) {
        this.recordRepository = recordRepository;
        this.tombstoneRepository = tombstoneRepository;
        this.parameterRepository = parameterRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public CourseRetentionRecordEntity onCourseArchived(UUID courseId, Instant archivedAt) {
        assertNotTombstoned(courseId);
        int years = readIntParam("PAR-16", 5);
        Instant base = archivedAt != null ? archivedAt : Instant.now();
        Instant expiresAt = base.plus(years * 365L, ChronoUnit.DAYS);
        return recordRepository.findById(courseId)
                .orElseGet(() -> recordRepository.save(
                        CourseRetentionRecordEntity.registerArchived(courseId, base, expiresAt, Instant.now())
                ));
    }

    @Transactional
    public List<CourseRetentionRecordEntity> evaluateDueWarnings(AuthenticatedUser actor) {
        assertAdmin(actor);
        int warningDays = readIntParam("PAR-17", 90);
        Instant now = Instant.now();
        Instant horizon = now.plus(warningDays, ChronoUnit.DAYS);
        List<CourseRetentionRecordEntity> notified = new ArrayList<>();
        for (CourseRetentionRecordEntity rec : recordRepository.findAllByOrderByExpiresAtAsc()) {
            // Silencio preserva: nunca se anonimiza automaticamente; solo se marca PENDING_DECISION.
            if ("ACTIVE_RETENTION".equals(rec.getStatus()) && !rec.getExpiresAt().isAfter(horizon)) {
                rec.markPendingDecision(now);
                recordRepository.save(rec);
                eventPublisher.publishRetentionWarningDue(rec.getCourseId(), rec.getExpiresAt(), warningDays);
                notified.add(rec);
            }
        }
        return notified;
    }

    @Transactional
    public CourseRetentionRecordEntity decide(
            UUID courseId,
            String decision,
            Integer extendYears,
            String note,
            AuthenticatedUser actor
    ) {
        assertAdmin(actor);
        CourseRetentionRecordEntity rec = recordRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("RETENTION_RECORD_NOT_FOUND", "Registro de retencion no encontrado."));
        String normalized = decision != null ? decision.trim().toUpperCase() : "";
        Instant now = Instant.now();
        String safeNote = note != null && !note.isBlank() ? note.trim() : "PAR-16 decision";

        if ("EXTEND".equals(normalized)) {
            int years = (extendYears != null && extendYears > 0) ? extendYears : 1;
            Instant newUntil = rec.getExpiresAt().plus(years * 365L, ChronoUnit.DAYS);
            rec.extend(newUntil, actor.userId(), safeNote, now);
            return recordRepository.save(rec);
        }
        if ("ANONYMIZE".equals(normalized)) {
            assertNotTombstoned(courseId);
            rec.markAnonymized(actor.userId(), safeNote, now);
            recordRepository.save(rec);
            tombstoneRepository.save(RetentionTombstoneEntity.create(courseId, actor.userId(), safeNote, now));
            String anonTag = "ANON-" + courseId.toString().substring(0, 8);
            eventPublisher.publishRetentionAnonymizationExecuted(courseId, actor.userId(), safeNote, anonTag);
            return rec;
        }
        throw DomainException.badRequest("INVALID_RETENTION_DECISION", "La decision debe ser EXTEND o ANONYMIZE.");
    }

    @Transactional(readOnly = true)
    public List<CourseRetentionRecordEntity> listRecords(AuthenticatedUser actor) {
        assertAdmin(actor);
        return recordRepository.findAllByOrderByExpiresAtAsc();
    }

    @Transactional(readOnly = true)
    public List<RetentionTombstoneEntity> listTombstones(AuthenticatedUser actor) {
        assertAdmin(actor);
        return tombstoneRepository.findAll();
    }

    @Transactional(readOnly = true)
    public void assertNotTombstoned(UUID courseId) {
        if (tombstoneRepository.existsById(courseId)) {
            throw DomainException.conflict(
                    "RETENTION_TOMBSTONE_ACTIVE",
                    "El curso posee un tombstone activo de anonimizacion y no puede restaurarse."
            );
        }
    }

    private void assertAdmin(AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Solo ADMIN puede gestionar politicas de retencion.");
        }
    }

    private int readIntParam(String code, int fallback) {
        return parameterRepository.findById(code)
                .map(p -> {
                    if (p.getValueJson() == null) return fallback;
                    if (p.getValueJson().isNumber()) return p.getValueJson().asInt(fallback);
                    String digits = p.getValueJson().asText("").replaceAll("[^0-9]", "");
                    return digits.isEmpty() ? fallback : Integer.parseInt(digits);
                })
                .orElse(fallback);
    }
}
