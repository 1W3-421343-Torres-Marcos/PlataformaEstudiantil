package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEnrollmentEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseRosterEntryEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.RosterAuditLogEntity;
import com.codepath.academic.domain.repository.CourseEnrollmentRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.CourseRosterEntryRepository;
import com.codepath.academic.domain.repository.RosterAuditLogRepository;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Gestion de padron por curso (CRUD + CSV acumulativo sin abortar lote valido) y codigo de invitacion (RF-USR-05b..05i).
 */
@Service
public class RosterService {

    private static final String INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final CourseRepository courseRepository;
    private final CourseRosterEntryRepository rosterRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final RosterAuditLogRepository auditRepository;
    private final AcademicEventPublisher eventPublisher;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public RosterService(
            CourseRepository courseRepository,
            CourseRosterEntryRepository rosterRepository,
            CourseEnrollmentRepository enrollmentRepository,
            RosterAuditLogRepository auditRepository,
            AcademicEventPublisher eventPublisher,
            Clock clock
    ) {
        this.courseRepository = courseRepository;
        this.rosterRepository = rosterRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.auditRepository = auditRepository;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public CourseView createCourseDraft(AuthenticatedUser actor, String code, String title, String description, String templateCode) {
        if (actor.role() != Role.PROFESOR && actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("COURSE_CREATION_FORBIDDEN", "Solo PROFESOR o ADMIN pueden crear cursos.");
        }
        String inviteCode = generateUniqueInviteCode();
        Instant now = clock.instant();
        CourseEntity course = CourseEntity.createDraft(
                UUID.randomUUID(),
                StringUtils.hasText(code) ? code.trim() : null,
                title.trim(),
                StringUtils.hasText(description) ? description.trim() : null,
                StringUtils.hasText(templateCode) ? templateCode.trim() : null,
                actor.userId(),
                inviteCode,
                now
        );
        courseRepository.save(course);
        auditRepository.save(RosterAuditLogEntity.of(
                course.getId(),
                actor.userId(),
                actor.role().name(),
                null,
                "COURSE_CREATED_DRAFT",
                null,
                actor.correlationId(),
                Map.of("title", course.getTitle())
        ));
        eventPublisher.publishCourseCreated(
                course.getId(),
                course.getProfessorId(),
                course.getTitle(),
                course.getStatus().name()
        );
        return CourseView.from(course);
    }

    @Transactional(readOnly = true)
    public List<CourseView> listManageableCourses(AuthenticatedUser actor) {
        if (actor.role() == Role.ADMIN) {
            return courseRepository.findAll().stream()
                    .filter(CourseEntity::isActive)
                    .map(CourseView::from)
                    .toList();
        }
        if (actor.role() == Role.PROFESOR) {
            return courseRepository.findByProfessorIdAndActiveTrueOrderByCreatedAtDesc(actor.userId()).stream()
                    .map(CourseView::from)
                    .toList();
        }
        throw DomainException.forbidden("COURSE_LIST_FORBIDDEN",
                "No existe listado publico de cursos; ingrese mediante codigo de invitacion.");
    }

    @Transactional(readOnly = true)
    public List<RosterEntryView> listRoster(UUID courseId, AuthenticatedUser actor) {
        CourseEntity course = findCourseAndAuthorizeManager(courseId, actor);
        return rosterRepository.findByCourseIdAndActiveTrueOrderByLegajoAsc(course.getId()).stream()
                .map(RosterEntryView::from)
                .toList();
    }

    @Transactional
    public RosterEntryView addRosterEntry(UUID courseId, String legajo, String email, AuthenticatedUser actor) {
        CourseEntity course = findCourseAndAuthorizeManager(courseId, actor);
        ensureNotArchived(course);

        String cleanLegajo = legajo.trim();
        String cleanEmail = email.trim().toLowerCase();
        validateLegajoAndEmail(cleanLegajo, cleanEmail);

        if (rosterRepository.existsByCourseIdAndLegajoIgnoreCaseAndActiveTrue(courseId, cleanLegajo)) {
            throw DomainException.conflict("ROSTER_DUPLICATE_LEGAJO", "El legajo ya figura activo en el padron.");
        }
        if (rosterRepository.existsByCourseIdAndEmailIgnoreCaseAndActiveTrue(courseId, cleanEmail)) {
            throw DomainException.conflict("ROSTER_DUPLICATE_EMAIL", "El email ya figura activo en el padron.");
        }

        CourseRosterEntryEntity entry = CourseRosterEntryEntity.create(
                courseId, cleanLegajo, cleanEmail, actor.userId(), clock.instant());
        rosterRepository.save(entry);
        promoteMatchingPendingEnrollment(courseId, cleanLegajo, cleanEmail, actor);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                null,
                "ROSTER_ENTRY_ADDED",
                null,
                actor.correlationId(),
                Map.of("legajo", cleanLegajo, "email", cleanEmail)
        ));
        return RosterEntryView.from(entry);
    }

    @Transactional
    public RosterEntryView updateRosterEntry(UUID courseId, UUID entryId, String legajo, String email, AuthenticatedUser actor) {
        CourseEntity course = findCourseAndAuthorizeManager(courseId, actor);
        ensureNotArchived(course);

        CourseRosterEntryEntity entry = rosterRepository.findByIdAndCourseIdAndActiveTrue(entryId, courseId)
                .orElseThrow(() -> DomainException.notFound("ROSTER_ENTRY_NOT_FOUND", "Entrada de padron no encontrada."));

        String cleanLegajo = legajo.trim();
        String cleanEmail = email.trim().toLowerCase();
        validateLegajoAndEmail(cleanLegajo, cleanEmail);

        if (!entry.getLegajo().equalsIgnoreCase(cleanLegajo)
                && rosterRepository.existsByCourseIdAndLegajoIgnoreCaseAndActiveTrue(courseId, cleanLegajo)) {
            throw DomainException.conflict("ROSTER_DUPLICATE_LEGAJO", "El legajo ya figura activo en el padron.");
        }
        if (!entry.getEmail().equalsIgnoreCase(cleanEmail)
                && rosterRepository.existsByCourseIdAndEmailIgnoreCaseAndActiveTrue(courseId, cleanEmail)) {
            throw DomainException.conflict("ROSTER_DUPLICATE_EMAIL", "El email ya figura activo en el padron.");
        }

        entry.update(cleanLegajo, cleanEmail);
        rosterRepository.save(entry);
        promoteMatchingPendingEnrollment(courseId, cleanLegajo, cleanEmail, actor);
        return RosterEntryView.from(entry);
    }

    @Transactional
    public void deactivateRosterEntry(UUID courseId, UUID entryId, AuthenticatedUser actor) {
        CourseEntity course = findCourseAndAuthorizeManager(courseId, actor);
        ensureNotArchived(course);

        CourseRosterEntryEntity entry = rosterRepository.findByIdAndCourseIdAndActiveTrue(entryId, courseId)
                .orElseThrow(() -> DomainException.notFound("ROSTER_ENTRY_NOT_FOUND", "Entrada de padron no encontrada."));
        entry.deactivate(clock.instant());
        rosterRepository.save(entry);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                null,
                "ROSTER_ENTRY_DEACTIVATED",
                null,
                actor.correlationId(),
                Map.of("entryId", entryId.toString(), "legajo", entry.getLegajo())
        ));
    }

    @Transactional
    public CsvImportReport importRosterCsv(UUID courseId, String csvContent, AuthenticatedUser actor) {
        CourseEntity course = findCourseAndAuthorizeManager(courseId, actor);
        ensureNotArchived(course);

        if (!StringUtils.hasText(csvContent)) {
            return new CsvImportReport(0, 0, 0, List.of());
        }

        String[] lines = csvContent.split("\\r?\\n");
        Set<String> batchLegajos = new HashSet<>();
        Set<String> batchEmails = new HashSet<>();
        List<CsvRowError> errors = new ArrayList<>();
        int importedCount = 0;
        int duplicateCount = 0;
        int processedRows = 0;
        boolean headerChecked = false;

        for (int i = 0; i < lines.length; i++) {
            int lineNumber = i + 1;
            String rawLine = lines[i].trim();
            if (rawLine.isEmpty()) {
                continue;
            }
            if (!headerChecked && isCsvHeader(rawLine)) {
                headerChecked = true;
                continue;
            }
            headerChecked = true;
            processedRows++;

            String delimiter = rawLine.contains(";") && !rawLine.contains(",") ? ";" : ",";
            String[] parts = rawLine.split(delimiter, -1);
            if (parts.length != 2) {
                errors.add(new CsvRowError(lineNumber, rawLine, "INVALID_COLUMNS", "Se esperan exactamente 2 columnas: legajo,email."));
                continue;
            }

            String cleanLegajo = parts[0].trim();
            String cleanEmail = parts[1].trim().toLowerCase();
            if (!StringUtils.hasText(cleanLegajo)) {
                errors.add(new CsvRowError(lineNumber, rawLine, "MISSING_LEGAJO", "El legajo es obligatorio."));
                continue;
            }
            if (!EMAIL_PATTERN.matcher(cleanEmail).matches()) {
                errors.add(new CsvRowError(lineNumber, rawLine, "INVALID_EMAIL", "Formato de email invalido."));
                continue;
            }

            String legajoKey = cleanLegajo.toLowerCase();
            if (!batchLegajos.add(legajoKey) || !batchEmails.add(cleanEmail)) {
                duplicateCount++;
                errors.add(new CsvRowError(lineNumber, rawLine, "DUPLICATE_IN_FILE", "Legajo o email duplicado dentro del CSV."));
                continue;
            }
            if (rosterRepository.existsByCourseIdAndLegajoIgnoreCaseAndActiveTrue(courseId, cleanLegajo)
                    || rosterRepository.existsByCourseIdAndEmailIgnoreCaseAndActiveTrue(courseId, cleanEmail)) {
                duplicateCount++;
                errors.add(new CsvRowError(lineNumber, rawLine, "DUPLICATE_IN_ROSTER", "Ya existe activo en el padron del curso."));
                continue;
            }

            CourseRosterEntryEntity entry = CourseRosterEntryEntity.create(
                    courseId, cleanLegajo, cleanEmail, actor.userId(), clock.instant());
            rosterRepository.save(entry);
            promoteMatchingPendingEnrollment(courseId, cleanLegajo, cleanEmail, actor);
            importedCount++;
        }

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                null,
                "ROSTER_CSV_IMPORTED",
                null,
                actor.correlationId(),
                Map.of("processedRows", processedRows, "importedCount", importedCount, "errorCount", errors.size())
        ));

        return new CsvImportReport(processedRows, importedCount, duplicateCount, errors);
    }

    @Transactional
    public InviteCodeView regenerateInviteCode(UUID courseId, AuthenticatedUser actor) {
        CourseEntity course = findCourseAndAuthorizeManager(courseId, actor);
        ensureNotArchived(course);

        Instant now = clock.instant();
        String newCode = generateUniqueInviteCode();
        course.rotateInviteCode(newCode, now);
        courseRepository.save(course);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                null,
                "INVITE_CODE_REGENERATED",
                null,
                actor.correlationId(),
                Map.of("rotatedAt", now.toString())
        ));
        return new InviteCodeView(course.getId(), course.getInviteCode(), course.getInviteCodeRotatedAt());
    }

    public CourseEntity findCourseAndAuthorizeManager(UUID courseId, AuthenticatedUser actor) {
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (actor.role() == Role.ADMIN) {
            return course;
        }
        if (actor.role() == Role.PROFESOR && course.getProfessorId().equals(actor.userId())) {
            return course;
        }
        throw DomainException.forbidden("COURSE_MANAGEMENT_FORBIDDEN", "Solo el profesor titular o ADMIN pueden administrar este curso.");
    }

    public void ensureNotArchived(CourseEntity course) {
        if (course.getStatus() == CourseStatus.ARCHIVED) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso esta archivado y es estrictamente solo lectura.");
        }
    }

    private void promoteMatchingPendingEnrollment(UUID courseId, String legajo, String email, AuthenticatedUser actor) {
        enrollmentRepository.findByCourseIdAndLegajoIgnoreCaseAndEmailIgnoreCase(courseId, legajo, email)
                .ifPresent(enrollment -> {
                    if (enrollment.getStatus().name().equals("PENDING_ROSTER")) {
                        enrollment.markValidated();
                        enrollmentRepository.save(enrollment);
                        auditRepository.save(RosterAuditLogEntity.of(
                                courseId,
                                actor.userId(),
                                actor.role().name(),
                                enrollment.getStudentUserId(),
                                "ENROLLMENT_AUTO_VALIDATED_FROM_ROSTER",
                                null,
                                actor.correlationId(),
                                Map.of("legajo", legajo, "email", email)
                        ));
                        eventPublisher.publishEnrollmentValidated(courseId, enrollment.getStudentUserId(), legajo, email);
                    }
                });
    }

    private void validateLegajoAndEmail(String legajo, String email) {
        if (!StringUtils.hasText(legajo)) {
            throw DomainException.badRequest("MISSING_LEGAJO", "El legajo es obligatorio.");
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw DomainException.badRequest("INVALID_EMAIL", "Formato de email invalido.");
        }
    }

    private boolean isCsvHeader(String rawLine) {
        String normalized = rawLine.replace(" ", "").toLowerCase();
        return "legajo,email".equals(normalized) || "legajo;email".equals(normalized);
    }

    private String generateUniqueInviteCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder("CP-");
            for (int i = 0; i < 6; i++) {
                sb.append(INVITE_ALPHABET.charAt(secureRandom.nextInt(INVITE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!courseRepository.existsByInviteCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No se pudo generar codigo de invitacion unico.");
    }

    public record CourseView(
            UUID id,
            String code,
            String title,
            String description,
            String templateCode,
            UUID professorId,
            CourseStatus status,
            String inviteCode,
            Instant plannedStartDate
    ) {
        public static CourseView from(CourseEntity course) {
            return new CourseView(
                    course.getId(),
                    course.getCode(),
                    course.getTitle(),
                    course.getDescription(),
                    course.getTemplateCode(),
                    course.getProfessorId(),
                    course.getStatus(),
                    course.getInviteCode(),
                    course.getPlannedStartDate()
            );
        }
    }

    public record RosterEntryView(UUID id, UUID courseId, String legajo, String email, boolean active, Instant createdAt) {
        public static RosterEntryView from(CourseRosterEntryEntity entity) {
            return new RosterEntryView(
                    entity.getId(),
                    entity.getCourseId(),
                    entity.getLegajo(),
                    entity.getEmail(),
                    entity.isActive(),
                    entity.getCreatedAt()
            );
        }
    }

    public record CsvRowError(int lineNumber, String rawLine, String errorCode, String message) {
    }

    public record CsvImportReport(int processedRows, int importedCount, int duplicateCount, List<CsvRowError> errors) {
    }

    public record InviteCodeView(UUID courseId, String inviteCode, Instant rotatedAt) {
    }
}
