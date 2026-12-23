package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEnrollmentEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseRosterEntryEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.EnrollmentStatus;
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

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admision por codigo de invitacion, bloqueo estricto PENDING_ROSTER y excepciones auditadas (RF-USR-05b..05i).
 */
@Service
public class EnrollmentService {

    private final CourseRepository courseRepository;
    private final CourseRosterEntryRepository rosterRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final RosterAuditLogRepository auditRepository;
    private final RosterService rosterService;
    private final AcademicEventPublisher eventPublisher;
    private final GuidedTourService guidedTourService;
    private final Clock clock;

    public EnrollmentService(
            CourseRepository courseRepository,
            CourseRosterEntryRepository rosterRepository,
            CourseEnrollmentRepository enrollmentRepository,
            RosterAuditLogRepository auditRepository,
            RosterService rosterService,
            AcademicEventPublisher eventPublisher,
            GuidedTourService guidedTourService,
            Clock clock
    ) {
        this.courseRepository = courseRepository;
        this.rosterRepository = rosterRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.auditRepository = auditRepository;
        this.rosterService = rosterService;
        this.eventPublisher = eventPublisher;
        this.guidedTourService = guidedTourService;
        this.clock = clock;
    }

    @Transactional
    public EnrollmentView joinByInviteCode(AuthenticatedUser student, String inviteCode) {
        if (student.role() != Role.ALUMNO) {
            throw DomainException.forbidden("ONLY_STUDENT_CAN_JOIN", "Solo usuarios con rol ALUMNO pueden unirse por invitacion.");
        }
        if (!StringUtils.hasText(student.email()) || !StringUtils.hasText(student.legajo())) {
            throw DomainException.badRequest("MISSING_STUDENT_IDENTITY_CLAIMS",
                    "Se requieren claims verificados email y legajo propagados por el Gateway.");
        }

        CourseEntity course = courseRepository.findByInviteCodeIgnoreCaseAndActiveTrue(inviteCode.trim())
                .orElseThrow(() -> DomainException.notFound("INVALID_INVITE_CODE", "Codigo de invitacion invalido."));

        if (course.getStatus() == CourseStatus.ARCHIVED) {
            throw DomainException.conflict("COURSE_ARCHIVED_INVITE_INVALID",
                    "El codigo de invitacion es invalido porque el curso se encuentra archivado.");
        }
        if (course.getStatus() != CourseStatus.ACTIVE) {
            throw DomainException.conflict("COURSE_NOT_ACTIVE", "El curso aun no esta activo para inscripciones.");
        }

        CourseEnrollmentEntity existing = enrollmentRepository
                .findByCourseIdAndStudentUserId(course.getId(), student.userId())
                .orElse(null);
        if (existing != null) {
            return EnrollmentView.from(existing);
        }

        String legajo = student.legajo().trim();
        String email = student.email().trim().toLowerCase();
        boolean inRoster = rosterRepository.existsByCourseIdAndLegajoIgnoreCaseAndEmailIgnoreCaseAndActiveTrue(
                course.getId(), legajo, email);

        EnrollmentStatus status = inRoster ? EnrollmentStatus.VALIDATED : EnrollmentStatus.PENDING_ROSTER;
        Instant now = clock.instant();
        CourseEnrollmentEntity saved = enrollmentRepository.save(CourseEnrollmentEntity.create(
                course.getId(),
                student.userId(),
                legajo,
                email,
                status,
                now
        ));

        auditRepository.save(RosterAuditLogEntity.of(
                course.getId(),
                student.userId(),
                student.role().name(),
                student.userId(),
                inRoster ? "ENROLLMENT_VALIDATED" : "ENROLLMENT_PENDING_ROSTER",
                null,
                student.correlationId(),
                Map.of("legajo", legajo, "email", email)
        ));

        if (inRoster) {
            eventPublisher.publishEnrollmentValidated(course.getId(), student.userId(), legajo, email);
            guidedTourService.triggerDeferredRewardIfEligible(student.userId(), course.getId());
        } else {
            eventPublisher.publishEnrollmentPending(course.getId(), student.userId(), course.getProfessorId(), legajo, email);
        }
        return EnrollmentView.from(saved);
    }

    @Transactional(readOnly = true)
    public EnrollmentView assertStudentHasCourseAccess(UUID courseId, AuthenticatedUser actor) {
        if (actor.role() == Role.ADMIN) {
            return new EnrollmentView(null, courseId, actor.userId(), actor.legajo(), actor.email(), EnrollmentStatus.VALIDATED, null, null, null);
        }
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (actor.role() == Role.PROFESOR && course.getProfessorId().equals(actor.userId())) {
            return new EnrollmentView(null, courseId, actor.userId(), actor.legajo(), actor.email(), EnrollmentStatus.VALIDATED, null, null, null);
        }

        CourseEnrollmentEntity enrollment = enrollmentRepository.findByCourseIdAndStudentUserId(courseId, actor.userId())
                .orElseThrow(() -> DomainException.forbidden("ENROLLMENT_REQUIRED", "No esta inscripto en este curso."));
        if (!enrollment.hasCourseAccess()) {
            throw DomainException.forbidden("ENROLLMENT_PENDING_ROSTER_BLOCKED",
                    "Acceso bloqueado: su legajo no figura en el padron del curso y aguarda validacion docente.");
        }
        return EnrollmentView.from(enrollment);
    }

    @Transactional(readOnly = true)
    public List<EnrollmentView> listPendingEnrollments(UUID courseId, AuthenticatedUser actor) {
        rosterService.findCourseAndAuthorizeManager(courseId, actor);
        return enrollmentRepository.findByCourseIdAndStatusOrderByCreatedAtAsc(courseId, EnrollmentStatus.PENDING_ROSTER)
                .stream()
                .map(EnrollmentView::from)
                .toList();
    }

    @Transactional
    public EnrollmentView approvePendingByAddingToRoster(UUID courseId, UUID enrollmentId, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        CourseEnrollmentEntity enrollment = enrollmentRepository.findByIdAndCourseId(enrollmentId, courseId)
                .orElseThrow(() -> DomainException.notFound("ENROLLMENT_NOT_FOUND", "Solicitud de inscripcion no encontrada."));

        if (enrollment.getStatus() != EnrollmentStatus.PENDING_ROSTER) {
            throw DomainException.conflict("ENROLLMENT_NOT_PENDING", "La inscripcion no esta en estado pendiente.");
        }

        if (!rosterRepository.existsByCourseIdAndLegajoIgnoreCaseAndEmailIgnoreCaseAndActiveTrue(
                courseId, enrollment.getLegajo(), enrollment.getEmail())) {
            if (rosterRepository.existsByCourseIdAndLegajoIgnoreCaseAndActiveTrue(courseId, enrollment.getLegajo())
                    || rosterRepository.existsByCourseIdAndEmailIgnoreCaseAndActiveTrue(courseId, enrollment.getEmail())) {
                throw DomainException.conflict("ROSTER_CONFLICT_ON_APPROVAL",
                        "Conflicto de legajo o email al intentar incorporar el alumno al padron.");
            }
            rosterRepository.save(CourseRosterEntryEntity.create(
                    courseId, enrollment.getLegajo(), enrollment.getEmail(), actor.userId(), clock.instant()));
        }

        enrollment.markValidated();
        enrollmentRepository.save(enrollment);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                enrollment.getStudentUserId(),
                "ENROLLMENT_APPROVED_VIA_ROSTER",
                null,
                actor.correlationId(),
                Map.of("legajo", enrollment.getLegajo(), "email", enrollment.getEmail())
        ));
        eventPublisher.publishEnrollmentValidated(courseId, enrollment.getStudentUserId(), enrollment.getLegajo(), enrollment.getEmail());
        guidedTourService.triggerDeferredRewardIfEligible(enrollment.getStudentUserId(), courseId);
        return EnrollmentView.from(enrollment);
    }

    @Transactional
    public EnrollmentView grantAuditedException(UUID courseId, UUID enrollmentId, String reason, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        if (!StringUtils.hasText(reason)) {
            throw DomainException.badRequest("EXCEPTION_REASON_REQUIRED", "El motivo de excepcion es obligatorio y auditado.");
        }

        CourseEnrollmentEntity enrollment = enrollmentRepository.findByIdAndCourseId(enrollmentId, courseId)
                .orElseThrow(() -> DomainException.notFound("ENROLLMENT_NOT_FOUND", "Solicitud de inscripcion no encontrada."));

        if (enrollment.getStatus() != EnrollmentStatus.PENDING_ROSTER) {
            throw DomainException.conflict("ENROLLMENT_NOT_PENDING", "Solo se puede otorgar excepcion a alumnos pendientes.");
        }

        Instant now = clock.instant();
        String cleanReason = reason.trim();
        enrollment.grantException(cleanReason, actor.userId(), now);
        enrollmentRepository.save(enrollment);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                enrollment.getStudentUserId(),
                "ENROLLMENT_EXCEPTION_GRANTED",
                cleanReason,
                actor.correlationId(),
                Map.of("legajo", enrollment.getLegajo(), "email", enrollment.getEmail())
        ));
        eventPublisher.publishEnrollmentExceptionGranted(
                courseId,
                enrollment.getStudentUserId(),
                actor.userId(),
                cleanReason,
                enrollment.getLegajo(),
                enrollment.getEmail()
        );
        guidedTourService.triggerDeferredRewardIfEligible(enrollment.getStudentUserId(), courseId);
        return EnrollmentView.from(enrollment);
    }

    @Transactional(readOnly = true)
    public List<StudentCourseEnrollmentView> listMyEnrollments(AuthenticatedUser actor) {
        if (actor.role() != Role.ALUMNO) {
            throw DomainException.forbidden("ONLY_STUDENT_ENROLLMENTS",
                    "Solo alumnos pueden consultar sus inscripciones propias.");
        }
        List<CourseEnrollmentEntity> enrollments = enrollmentRepository
                .findByStudentUserIdOrderByCreatedAtDesc(actor.userId());
        if (enrollments.isEmpty()) {
            return List.of();
        }
        Map<UUID, CourseEntity> coursesById = courseRepository
                .findAllById(enrollments.stream().map(CourseEnrollmentEntity::getCourseId).toList())
                .stream()
                .filter(CourseEntity::isActive)
                .collect(Collectors.toMap(CourseEntity::getId, Function.identity()));

        return enrollments.stream()
                .filter(e -> coursesById.containsKey(e.getCourseId()))
                .map(e -> {
                    CourseEntity course = coursesById.get(e.getCourseId());
                    return new StudentCourseEnrollmentView(
                            e.getId(),
                            course.getId(),
                            course.getCode(),
                            course.getTitle(),
                            course.getStatus(),
                            e.getStatus(),
                            e.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<EnrollmentView> listAllAuditedExceptions(AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Consulta global de excepciones restringida a ADMIN.");
        }
        return enrollmentRepository.findByStatusOrderByExceptionGrantedAtDesc(EnrollmentStatus.EXCEPTION_GRANTED)
                .stream()
                .map(EnrollmentView::from)
                .toList();
    }

    public record EnrollmentView(
            UUID id,
            UUID courseId,
            UUID studentUserId,
            String legajo,
            String email,
            EnrollmentStatus status,
            String exceptionReason,
            UUID exceptionGrantedBy,
            Instant exceptionGrantedAt
    ) {
        public static EnrollmentView from(CourseEnrollmentEntity entity) {
            return new EnrollmentView(
                    entity.getId(),
                    entity.getCourseId(),
                    entity.getStudentUserId(),
                    entity.getLegajo(),
                    entity.getEmail(),
                    entity.getStatus(),
                    entity.getExceptionReason(),
                    entity.getExceptionGrantedBy(),
                    entity.getExceptionGrantedAt()
            );
        }
    }

    public record StudentCourseEnrollmentView(
            UUID enrollmentId,
            UUID courseId,
            String courseCode,
            String courseTitle,
            CourseStatus courseStatus,
            EnrollmentStatus enrollmentStatus,
            Instant createdAt
    ) {
    }
}
