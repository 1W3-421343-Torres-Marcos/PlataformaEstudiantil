package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEnrollmentEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.CourseTemplateEntity;
import com.codepath.academic.domain.model.EnrollmentStatus;
import com.codepath.academic.domain.model.RoadmapSectionEntity;
import com.codepath.academic.domain.model.RosterAuditLogEntity;
import com.codepath.academic.domain.port.AiCalibrationGateway;
import com.codepath.academic.domain.port.GamificationClosureGateway;
import com.codepath.academic.domain.repository.CourseEnrollmentRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.CourseRosterEntryRepository;
import com.codepath.academic.domain.repository.CourseTemplateRepository;
import com.codepath.academic.domain.repository.RoadmapNodeRepository;
import com.codepath.academic.domain.repository.RoadmapSectionRepository;
import com.codepath.academic.domain.repository.RosterAuditLogRepository;
import com.codepath.academic.domain.service.RosterService.CourseView;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Creacion de cursos desde templates y transiciones bloqueantes draft -> activo -> archivado (RF-CUR-01..09, RF-IA-36).
 */
@Service
public class CourseLifecycleService {

    private final CourseTemplateRepository templateRepository;
    private final CourseRepository courseRepository;
    private final CourseRosterEntryRepository rosterRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final RoadmapSectionRepository sectionRepository;
    private final RoadmapNodeRepository nodeRepository;
    private final RosterAuditLogRepository auditRepository;
    private final RosterService rosterService;
    private final ParameterCacheReader parameterCacheReader;
    private final AiCalibrationGateway aiCalibrationGateway;
    private final GamificationClosureGateway gamificationClosureGateway;
    private final AcademicEventPublisher eventPublisher;
    private final GuidedTourService guidedTourService;
    private final Clock clock;

    public CourseLifecycleService(
            CourseTemplateRepository templateRepository,
            CourseRepository courseRepository,
            CourseRosterEntryRepository rosterRepository,
            CourseEnrollmentRepository enrollmentRepository,
            RoadmapSectionRepository sectionRepository,
            RoadmapNodeRepository nodeRepository,
            RosterAuditLogRepository auditRepository,
            RosterService rosterService,
            ParameterCacheReader parameterCacheReader,
            AiCalibrationGateway aiCalibrationGateway,
            GamificationClosureGateway gamificationClosureGateway,
            AcademicEventPublisher eventPublisher,
            GuidedTourService guidedTourService,
            Clock clock
    ) {
        this.templateRepository = templateRepository;
        this.courseRepository = courseRepository;
        this.rosterRepository = rosterRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.sectionRepository = sectionRepository;
        this.nodeRepository = nodeRepository;
        this.auditRepository = auditRepository;
        this.rosterService = rosterService;
        this.parameterCacheReader = parameterCacheReader;
        this.aiCalibrationGateway = aiCalibrationGateway;
        this.gamificationClosureGateway = gamificationClosureGateway;
        this.eventPublisher = eventPublisher;
        this.guidedTourService = guidedTourService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CourseTemplateView> listTemplates() {
        return templateRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(CourseTemplateView::from)
                .toList();
    }

    @Transactional
    public CourseView createFromTemplate(
            AuthenticatedUser actor,
            String templateCode,
            String code,
            String title,
            String description
    ) {
        if (actor.role() != Role.PROFESOR && actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("COURSE_CREATION_FORBIDDEN", "Solo PROFESOR o ADMIN pueden crear cursos.");
        }
        guidedTourService.assertTourCompletedForOperation(actor);

        CourseTemplateEntity template = templateRepository.findById(templateCode.trim().toUpperCase())
                .filter(CourseTemplateEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("TEMPLATE_NOT_FOUND", "Plantilla de curso no encontrada."));

        String resolvedTitle = StringUtils.hasText(title) ? title.trim() : template.getName();
        String resolvedDesc = StringUtils.hasText(description) ? description.trim() : template.getDescription();

        CourseView createdCourse = rosterService.createCourseDraft(
                actor,
                code,
                resolvedTitle,
                resolvedDesc,
                template.getCode()
        );

        int par08Threshold = parameterCacheReader.getPar08SectionXpThreshold();
        Instant now = clock.instant();
        JsonNode sections = template.getDefaultSectionsJson();
        if (sections != null && sections.isArray()) {
            for (JsonNode sec : sections) {
                int orderIndex = sec.path("orderIndex").asInt(0);
                String secTitle = sec.path("title").asText("Seccion " + (orderIndex + 1));
                String secDesc = sec.path("description").asText("");
                int threshold = orderIndex * par08Threshold;
                sectionRepository.save(RoadmapSectionEntity.create(
                        createdCourse.id(), secTitle, secDesc, orderIndex, threshold, now));
            }
        }
        return createdCourse;
    }

    @Transactional
    public CourseView activateCourse(UUID courseId, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        if (course.getStatus() != CourseStatus.DRAFT) {
            throw DomainException.conflict("INVALID_COURSE_STATE", "Solo un curso en estado DRAFT puede activarse.");
        }

        if (rosterRepository.countByCourseIdAndActiveTrue(courseId) <= 0) {
            throw DomainException.conflict("COURSE_ROSTER_REQUIRED",
                    "No se puede activar un curso sin padron cargado.");
        }

        // Regla inamovible #4: cero override incluso para ADMIN si ms-ai no aprobo la calibracion.
        if (!aiCalibrationGateway.isCalibrationApproved(courseId)) {
            throw DomainException.conflict("AI_CALIBRATION_REQUIRED",
                    "No se puede activar el curso sin calibracion aprobada del evaluador de IA (sin override).");
        }

        course.activate();
        courseRepository.save(course);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                null,
                "COURSE_ACTIVATED",
                null,
                actor.correlationId(),
                Map.of("title", course.getTitle())
        ));
        eventPublisher.publishCourseActivated(courseId, actor.userId());
        return CourseView.from(course);
    }

    @Transactional
    public CourseView archiveCourse(UUID courseId, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        if (course.getStatus() != CourseStatus.ACTIVE) {
            throw DomainException.conflict("INVALID_COURSE_STATE", "Solo un curso en estado ACTIVE puede archivarse.");
        }

        if (aiCalibrationGateway.hasPendingDeferredScores(courseId)) {
            throw DomainException.conflict("PENDING_DEFERRED_AI_SCORES",
                    "No se puede archivar el curso mientras existan evaluaciones de IA diferidas pendientes.");
        }

        if (!gamificationClosureGateway.areFinalGradesConfirmed(courseId)) {
            throw DomainException.conflict("FINAL_GRADES_NOT_CONFIRMED",
                    "No se puede archivar el curso sin estados academicos finales confirmados.");
        }

        Instant archivedAt = clock.instant();
        course.archive(archivedAt);
        courseRepository.save(course);

        auditRepository.save(RosterAuditLogEntity.of(
                courseId,
                actor.userId(),
                actor.role().name(),
                null,
                "COURSE_ARCHIVED",
                null,
                actor.correlationId(),
                Map.of("archivedAt", archivedAt.toString())
        ));
        eventPublisher.publishCourseArchived(courseId, archivedAt);
        return CourseView.from(course);
    }

    @Transactional
    public CourseView updateCourseSchedule(UUID courseId, Instant plannedStartDate, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);
        course.updatePlannedStartDate(plannedStartDate);
        courseRepository.save(course);
        eventPublisher.publishCourseScheduleUpdated(courseId, plannedStartDate);
        return CourseView.from(course);
    }

    @Transactional
    public ResyncResult resyncGamification(UUID courseId, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Re-sincronizacion restringida a ADMIN.");
        }
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));

        eventPublisher.publishCourseCreated(
                course.getId(),
                course.getProfessorId(),
                course.getTitle(),
                course.getStatus().name()
        );
        List<UUID> mandatoryIds = nodeRepository.findActiveMandatoryChallengeIdsByCourseId(courseId);
        eventPublisher.publishRoadmapMandatoryUpdated(courseId, mandatoryIds);

        int enrollmentsPublished = 0;
        for (CourseEnrollmentEntity e : enrollmentRepository.findByCourseIdAndStatusOrderByCreatedAtAsc(
                courseId, EnrollmentStatus.VALIDATED)) {
            eventPublisher.publishEnrollmentValidated(courseId, e.getStudentUserId(), e.getLegajo(), e.getEmail());
            enrollmentsPublished++;
        }
        for (CourseEnrollmentEntity e : enrollmentRepository.findByCourseIdAndStatusOrderByCreatedAtAsc(
                courseId, EnrollmentStatus.EXCEPTION_GRANTED)) {
            eventPublisher.publishEnrollmentExceptionGranted(
                    courseId,
                    e.getStudentUserId(),
                    e.getExceptionGrantedBy() != null ? e.getExceptionGrantedBy() : actor.userId(),
                    e.getExceptionReason() != null ? e.getExceptionReason() : "RESYNC_F2",
                    e.getLegajo(),
                    e.getEmail()
            );
            enrollmentsPublished++;
        }
        return new ResyncResult(courseId, mandatoryIds.size(), enrollmentsPublished);
    }

    public record ResyncResult(UUID courseId, int mandatoryChallengesCount, int enrollmentsPublished) {
    }

    public record CourseTemplateView(String code, String name, String description, JsonNode defaultSections) {
        public static CourseTemplateView from(CourseTemplateEntity entity) {
            return new CourseTemplateView(
                    entity.getCode(),
                    entity.getName(),
                    entity.getDescription(),
                    entity.getDefaultSectionsJson()
            );
        }
    }
}
