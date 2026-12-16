package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.RoadmapNodeEntity;
import com.codepath.academic.domain.model.RoadmapSectionEntity;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.RoadmapNodeRepository;
import com.codepath.academic.domain.repository.RoadmapSectionRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Roadmaps lineales con desbloqueo de secciones por umbral XP (PAR-08) y modo solo lectura en ARCHIVED (RF-CUR-04..09).
 */
@Service
public class RoadmapService {

    private final CourseRepository courseRepository;
    private final RoadmapSectionRepository sectionRepository;
    private final RoadmapNodeRepository nodeRepository;
    private final StudentCourseXpRepository xpRepository;
    private final RosterService rosterService;
    private final EnrollmentService enrollmentService;
    private final ParameterCacheReader parameterCacheReader;
    private final AcademicEventPublisher eventPublisher;
    private final Clock clock;

    public RoadmapService(
            CourseRepository courseRepository,
            RoadmapSectionRepository sectionRepository,
            RoadmapNodeRepository nodeRepository,
            StudentCourseXpRepository xpRepository,
            RosterService rosterService,
            EnrollmentService enrollmentService,
            ParameterCacheReader parameterCacheReader,
            AcademicEventPublisher eventPublisher,
            Clock clock
    ) {
        this.courseRepository = courseRepository;
        this.sectionRepository = sectionRepository;
        this.nodeRepository = nodeRepository;
        this.xpRepository = xpRepository;
        this.rosterService = rosterService;
        this.enrollmentService = enrollmentService;
        this.parameterCacheReader = parameterCacheReader;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CourseRoadmapView getCourseRoadmap(UUID courseId, AuthenticatedUser actor) {
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);

        boolean manager = actor.role() == Role.ADMIN
                || (actor.role() == Role.PROFESOR && course.getProfessorId().equals(actor.userId()));
        int studentXp = manager ? Integer.MAX_VALUE : xpRepository
                .findById(new StudentCourseXpEntity.StudentCourseXpId(courseId, actor.userId()))
                .map(StudentCourseXpEntity::getTotalXp)
                .orElse(0);

        List<RoadmapSectionEntity> sections = sectionRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAsc(courseId);
        List<UUID> sectionIds = sections.stream().map(RoadmapSectionEntity::getId).toList();
        Map<UUID, List<RoadmapNodeView>> nodesBySection = sectionIds.isEmpty()
                ? Map.of()
                : nodeRepository.findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(sectionIds).stream()
                        .collect(Collectors.groupingBy(
                                RoadmapNodeEntity::getSectionId,
                                Collectors.mapping(RoadmapNodeView::from, Collectors.toList())
                        ));

        List<RoadmapSectionView> sectionViews = new ArrayList<>();
        for (RoadmapSectionEntity sec : sections) {
            boolean unlocked = manager || sec.getOrderIndex() == 0 || studentXp >= sec.getUnlockXpThreshold();
            String secStatus = unlocked ? "AVAILABLE" : "LOCKED";
            List<RoadmapNodeView> nodes = unlocked ? nodesBySection.getOrDefault(sec.getId(), List.of()) : List.of();
            sectionViews.add(new RoadmapSectionView(
                    sec.getId(),
                    sec.getTitle(),
                    sec.getDescription(),
                    sec.getOrderIndex(),
                    sec.getUnlockXpThreshold(),
                    unlocked,
                    secStatus,
                    nodes
            ));
        }

        return new CourseRoadmapView(
                course.getId(),
                course.getTitle(),
                course.getStatus(),
                course.getStatus() == CourseStatus.ARCHIVED,
                manager ? 0 : studentXp,
                sectionViews
        );
    }

    @Transactional
    public RoadmapSectionView addSection(
            UUID courseId,
            String title,
            String description,
            int orderIndex,
            Integer unlockXpThreshold,
            AuthenticatedUser actor
    ) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        if (sectionRepository.existsByCourseIdAndOrderIndexAndActiveTrue(courseId, orderIndex)) {
            throw DomainException.conflict("SECTION_ORDER_EXISTS", "Ya existe una seccion activa en esa posicion.");
        }

        int threshold = unlockXpThreshold != null
                ? Math.max(0, unlockXpThreshold)
                : Math.max(0, orderIndex) * parameterCacheReader.getPar08SectionXpThreshold();
        RoadmapSectionEntity saved = sectionRepository.save(RoadmapSectionEntity.create(
                courseId, title, description, orderIndex, threshold, clock.instant()));

        return new RoadmapSectionView(
                saved.getId(),
                saved.getTitle(),
                saved.getDescription(),
                saved.getOrderIndex(),
                saved.getUnlockXpThreshold(),
                true,
                "AVAILABLE",
                List.of()
        );
    }

    @Transactional
    public RoadmapSectionView updateSection(
            UUID courseId,
            UUID sectionId,
            String title,
            String description,
            int unlockXpThreshold,
            AuthenticatedUser actor
    ) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        RoadmapSectionEntity section = sectionRepository.findByIdAndCourseIdAndActiveTrue(sectionId, courseId)
                .orElseThrow(() -> DomainException.notFound("SECTION_NOT_FOUND", "Seccion no encontrada."));
        section.update(title, description, Math.max(0, unlockXpThreshold));
        sectionRepository.save(section);

        List<RoadmapNodeView> nodes = nodeRepository.findBySectionIdAndActiveTrueOrderByOrderIndexAsc(sectionId).stream()
                .map(RoadmapNodeView::from)
                .toList();
        return new RoadmapSectionView(
                section.getId(),
                section.getTitle(),
                section.getDescription(),
                section.getOrderIndex(),
                section.getUnlockXpThreshold(),
                true,
                "AVAILABLE",
                nodes
        );
    }

    @Transactional
    public void deactivateSection(UUID courseId, UUID sectionId, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        RoadmapSectionEntity section = sectionRepository.findByIdAndCourseIdAndActiveTrue(sectionId, courseId)
                .orElseThrow(() -> DomainException.notFound("SECTION_NOT_FOUND", "Seccion no encontrada."));
        section.deactivate(clock.instant());
        sectionRepository.save(section);
        publishMandatoryChallenges(courseId);
    }

    @Transactional
    public RoadmapNodeView addNode(
            UUID courseId,
            UUID sectionId,
            UUID challengeId,
            String title,
            int orderIndex,
            boolean mandatory,
            AuthenticatedUser actor
    ) {
        return addNode(courseId, sectionId, challengeId, title, orderIndex, mandatory, null, actor);
    }

    @Transactional
    public RoadmapNodeView addNode(
            UUID courseId,
            UUID sectionId,
            UUID challengeId,
            String title,
            int orderIndex,
            boolean mandatory,
            String notificationMessage,
            AuthenticatedUser actor
    ) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        RoadmapSectionEntity section = sectionRepository.findByIdAndCourseIdAndActiveTrue(sectionId, courseId)
                .orElseThrow(() -> DomainException.notFound("SECTION_NOT_FOUND", "Seccion no encontrada."));
        if (challengeId != null && nodeRepository.existsActiveChallengeInCourseRoadmap(courseId, challengeId)) {
            throw DomainException.conflict("CHALLENGE_ALREADY_IN_ROADMAP",
                    "Este desafio ya esta vinculado al roadmap activo de este curso.");
        }
        RoadmapNodeEntity saved = nodeRepository.save(RoadmapNodeEntity.create(
                section.getId(), challengeId, title, orderIndex, mandatory, clock.instant()));
        publishMandatoryChallenges(courseId);
        if (challengeId != null) {
            eventPublisher.publishChallengePublished(
                    courseId,
                    challengeId,
                    saved.getId(),
                    title,
                    mandatory,
                    notificationMessage
            );
        }
        return RoadmapNodeView.from(saved);
    }

    @Transactional
    public void deactivateNode(UUID courseId, UUID sectionId, UUID nodeId, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        sectionRepository.findByIdAndCourseIdAndActiveTrue(sectionId, courseId)
                .orElseThrow(() -> DomainException.notFound("SECTION_NOT_FOUND", "Seccion no encontrada."));
        RoadmapNodeEntity node = nodeRepository.findByIdAndSectionIdAndActiveTrue(nodeId, sectionId)
                .orElseThrow(() -> DomainException.notFound("NODE_NOT_FOUND", "Nodo no encontrado."));
        node.deactivate(clock.instant());
        nodeRepository.save(node);
        publishMandatoryChallenges(courseId);
    }

    private void publishMandatoryChallenges(UUID courseId) {
        List<UUID> mandatoryChallengeIds = nodeRepository.findActiveMandatoryChallengeIdsByCourseId(courseId);
        eventPublisher.publishRoadmapMandatoryUpdated(courseId, mandatoryChallengeIds);
    }

    public record RoadmapNodeView(UUID id, UUID challengeId, String title, int orderIndex, boolean mandatory) {
        public static RoadmapNodeView from(RoadmapNodeEntity entity) {
            return new RoadmapNodeView(
                    entity.getId(),
                    entity.getChallengeId(),
                    entity.getTitle(),
                    entity.getOrderIndex(),
                    entity.isMandatory()
            );
        }
    }

    public record RoadmapSectionView(
            UUID id,
            String title,
            String description,
            int orderIndex,
            int unlockXpThreshold,
            boolean unlocked,
            String status,
            List<RoadmapNodeView> nodes
    ) {
    }

    public record CourseRoadmapView(
            UUID courseId,
            String title,
            CourseStatus courseStatus,
            boolean readOnly,
            int studentXp,
            List<RoadmapSectionView> sections
    ) {
    }
}
