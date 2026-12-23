package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.RoadmapEdgeEntity;
import com.codepath.academic.domain.model.RoadmapNodeEntity;
import com.codepath.academic.domain.model.RoadmapSectionEntity;
import com.codepath.academic.domain.model.StudentCourseBadgeCacheEntity;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.model.SubmissionStatus;
import com.codepath.academic.domain.repository.ChallengeSubmissionRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.RoadmapEdgeRepository;
import com.codepath.academic.domain.repository.RoadmapNodeRepository;
import com.codepath.academic.domain.repository.RoadmapSectionRepository;
import com.codepath.academic.domain.repository.StudentCourseBadgeCacheRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Roadmaps lineales con desbloqueo de secciones por umbral XP (PAR-08) y modo solo lectura en ARCHIVED (RF-CUR-04..09).
 */
@Service
public class RoadmapService {

    private static final Set<String> ALLOWED_UNLOCK_RULES =
            Set.of("XP_THRESHOLD", "BADGE", "CHALLENGE", "DATE", "COMPOSITE_ALL");

    private final CourseRepository courseRepository;
    private final RoadmapSectionRepository sectionRepository;
    private final RoadmapNodeRepository nodeRepository;
    private final RoadmapEdgeRepository edgeRepository;
    private final StudentCourseXpRepository xpRepository;
    private final StudentCourseBadgeCacheRepository badgeCacheRepository;
    private final ChallengeSubmissionRepository submissionRepository;
    private final RosterService rosterService;
    private final EnrollmentService enrollmentService;
    private final ParameterCacheReader parameterCacheReader;
    private final AcademicEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public RoadmapService(
            CourseRepository courseRepository,
            RoadmapSectionRepository sectionRepository,
            RoadmapNodeRepository nodeRepository,
            RoadmapEdgeRepository edgeRepository,
            StudentCourseXpRepository xpRepository,
            StudentCourseBadgeCacheRepository badgeCacheRepository,
            ChallengeSubmissionRepository submissionRepository,
            RosterService rosterService,
            EnrollmentService enrollmentService,
            ParameterCacheReader parameterCacheReader,
            AcademicEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.courseRepository = courseRepository;
        this.sectionRepository = sectionRepository;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.xpRepository = xpRepository;
        this.badgeCacheRepository = badgeCacheRepository;
        this.submissionRepository = submissionRepository;
        this.rosterService = rosterService;
        this.enrollmentService = enrollmentService;
        this.parameterCacheReader = parameterCacheReader;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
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
        List<RoadmapEdgeEntity> edges = edgeRepository.findByCourseIdAndActiveTrue(courseId);
        List<UUID> sectionIds = sections.stream().map(RoadmapSectionEntity::getId).toList();
        Map<UUID, List<RoadmapNodeView>> nodesBySection = sectionIds.isEmpty()
                ? Map.of()
                : nodeRepository.findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(sectionIds).stream()
                        .collect(Collectors.groupingBy(
                                RoadmapNodeEntity::getSectionId,
                                Collectors.mapping(RoadmapNodeView::from, Collectors.toList())
                        ));

        Set<String> earnedBadges = manager ? Set.of() : badgeCacheRepository
                .findByIdCourseIdAndIdStudentUserId(courseId, actor.userId()).stream()
                .map(b -> b.getId().getBadgeCode().toUpperCase())
                .collect(Collectors.toSet());

        Map<UUID, Set<UUID>> predecessorsByTarget = new HashMap<>();
        for (RoadmapEdgeEntity e : edges) {
            predecessorsByTarget.computeIfAbsent(e.getTargetSectionId(), k -> new HashSet<>()).add(e.getSourceSectionId());
        }

        Instant now = clock.instant();
        Map<UUID, Boolean> unlockedBySectionId = new HashMap<>();
        List<RoadmapSectionView> sectionViews = new ArrayList<>();
        for (RoadmapSectionEntity sec : sections) {
            List<String> missing = new ArrayList<>();
            boolean unlocked;
            if (manager || sec.getOrderIndex() == 0) {
                unlocked = true;
            } else {
                evaluateUnlockRule(sec, courseId, actor.userId(), studentXp, earnedBadges, now, missing);
                unlocked = missing.isEmpty();
            }
            unlockedBySectionId.put(sec.getId(), unlocked);
            sectionViews.add(toSectionView(sec, unlocked, missing, nodesBySection.getOrDefault(sec.getId(), List.of())));
        }

        // Segunda pasada: validar que las secciones predecesoras en el grafo tambien esten desbloqueadas
        if (!manager && !edges.isEmpty()) {
            List<RoadmapSectionView> adjusted = new ArrayList<>(sectionViews.size());
            for (RoadmapSectionView sv : sectionViews) {
                Set<UUID> preds = predecessorsByTarget.getOrDefault(sv.id(), Set.of());
                boolean predBlocked = preds.stream().anyMatch(pid -> Boolean.FALSE.equals(unlockedBySectionId.get(pid)));
                if (predBlocked && sv.unlocked()) {
                    List<String> m = new ArrayList<>(sv.missingConditions());
                    m.add("PREDECESSOR_LOCKED");
                    adjusted.add(new RoadmapSectionView(
                            sv.id(), sv.title(), sv.description(), sv.orderIndex(), sv.unlockXpThreshold(),
                            false, "LOCKED", List.of(),
                            sv.posX(), sv.posY(), sv.unlockRuleType(), sv.unlockBadgeCode(),
                            sv.unlockChallengeId(), sv.unlockDate(), sv.unlockRules(), m
                    ));
                } else {
                    adjusted.add(sv);
                }
            }
            sectionViews = adjusted;
        }

        List<RoadmapEdgeView> edgeViews = edges.stream().map(RoadmapEdgeView::from).toList();
        return new CourseRoadmapView(
                course.getId(),
                course.getTitle(),
                course.getStatus(),
                course.getStatus() == CourseStatus.ARCHIVED,
                manager ? 0 : studentXp,
                sectionViews,
                edgeViews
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

        return toSectionView(saved, true, List.of(), List.of());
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
        return updateSection(courseId, sectionId, title, description, unlockXpThreshold, null, actor);
    }

    @Transactional
    public RoadmapSectionView updateSection(
            UUID courseId,
            UUID sectionId,
            String title,
            String description,
            int unlockXpThreshold,
            UnlockRuleInput unlockRule,
            AuthenticatedUser actor
    ) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        RoadmapSectionEntity section = sectionRepository.findByIdAndCourseIdAndActiveTrue(sectionId, courseId)
                .orElseThrow(() -> DomainException.notFound("SECTION_NOT_FOUND", "Seccion no encontrada."));
        section.update(title, description, Math.max(0, unlockXpThreshold));
        if (unlockRule != null) {
            String ruleType = normalizeRuleType(unlockRule.unlockRuleType());
            String badge = unlockRule.unlockBadgeCode() != null && !unlockRule.unlockBadgeCode().isBlank()
                    ? unlockRule.unlockBadgeCode().trim().toUpperCase() : null;
            section.updateUnlockRule(ruleType, badge, unlockRule.unlockChallengeId(), unlockRule.unlockDate(), unlockRule.unlockRules());
        }
        sectionRepository.save(section);

        List<RoadmapNodeView> nodes = nodeRepository.findBySectionIdAndActiveTrueOrderByOrderIndexAsc(sectionId).stream()
                .map(RoadmapNodeView::from)
                .toList();
        return toSectionView(section, true, List.of(), nodes);
    }

    @Transactional
    public CourseRoadmapView updateLayout(UUID courseId, LayoutUpdateCommand cmd, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);

        List<RoadmapSectionEntity> sections = sectionRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAsc(courseId);
        Map<UUID, RoadmapSectionEntity> sectionMap = sections.stream()
                .collect(Collectors.toMap(RoadmapSectionEntity::getId, s -> s));

        if (cmd.sectionPositions() != null) {
            for (SectionPositionInput sp : cmd.sectionPositions()) {
                RoadmapSectionEntity sec = sectionMap.get(sp.sectionId());
                if (sec != null) {
                    sec.updatePosition(sp.posX(), sp.posY());
                    sectionRepository.save(sec);
                }
            }
        }

        if (cmd.edges() != null) {
            for (EdgeInput e : cmd.edges()) {
                if (e.sourceSectionId() == null || e.targetSectionId() == null
                        || !sectionMap.containsKey(e.sourceSectionId())
                        || !sectionMap.containsKey(e.targetSectionId())) {
                    throw DomainException.badRequest("INVALID_ROADMAP_EDGE",
                            "Las aristas deben conectar secciones activas del mismo curso.");
                }
                if (e.sourceSectionId().equals(e.targetSectionId())) {
                    throw DomainException.badRequest("ROADMAP_CYCLE_DETECTED", "No se permiten ciclos ni auto-conexiones en el roadmap.");
                }
            }
            if (hasCycle(sectionMap.keySet(), cmd.edges())) {
                throw DomainException.badRequest("ROADMAP_CYCLE_DETECTED",
                        "El grafo contiene un ciclo. El roadmap debe ser un DAG aciclico.");
            }
            Instant now = clock.instant();
            List<RoadmapEdgeEntity> existing = edgeRepository.findByCourseIdAndActiveTrue(courseId);
            for (RoadmapEdgeEntity old : existing) {
                old.deactivate(now);
                edgeRepository.save(old);
            }
            edgeRepository.flush();
            Set<String> seen = new HashSet<>();
            for (EdgeInput e : cmd.edges()) {
                String key = e.sourceSectionId() + "->" + e.targetSectionId();
                if (seen.add(key)) {
                    edgeRepository.save(RoadmapEdgeEntity.create(courseId, e.sourceSectionId(), e.targetSectionId(), now));
                }
            }
        }
        return getCourseRoadmap(courseId, actor);
    }

    private boolean hasCycle(Set<UUID> nodes, List<EdgeInput> edges) {
        Map<UUID, List<UUID>> adj = new HashMap<>();
        for (EdgeInput e : edges) {
            adj.computeIfAbsent(e.sourceSectionId(), k -> new ArrayList<>()).add(e.targetSectionId());
        }
        Map<UUID, Integer> color = new HashMap<>();
        for (UUID node : nodes) {
            if (color.getOrDefault(node, 0) == 0 && dfsCycle(node, adj, color)) {
                return true;
            }
        }
        return false;
    }

    private boolean dfsCycle(UUID start, Map<UUID, List<UUID>> adj, Map<UUID, Integer> color) {
        Deque<UUID> stack = new ArrayDeque<>();
        Deque<Integer> idxStack = new ArrayDeque<>();
        color.put(start, 1);
        stack.push(start);
        idxStack.push(0);
        while (!stack.isEmpty()) {
            UUID curr = stack.peek();
            int idx = idxStack.pop();
            List<UUID> neighbors = adj.getOrDefault(curr, List.of());
            if (idx < neighbors.size()) {
                idxStack.push(idx + 1);
                UUID next = neighbors.get(idx);
                int c = color.getOrDefault(next, 0);
                if (c == 1) {
                    return true;
                }
                if (c == 0) {
                    color.put(next, 1);
                    stack.push(next);
                    idxStack.push(0);
                }
            } else {
                color.put(curr, 2);
                stack.pop();
            }
        }
        return false;
    }

    private void evaluateUnlockRule(
            RoadmapSectionEntity sec,
            UUID courseId,
            UUID studentUserId,
            int studentXp,
            Set<String> earnedBadges,
            Instant now,
            List<String> missing
    ) {
        String ruleType = sec.getUnlockRuleType() != null ? sec.getUnlockRuleType() : "XP_THRESHOLD";
        switch (ruleType) {
            case "XP_THRESHOLD" -> {
                if (studentXp < sec.getUnlockXpThreshold()) {
                    missing.add("XP_REQUIRED:" + sec.getUnlockXpThreshold());
                }
            }
            case "BADGE" -> {
                String req = sec.getUnlockBadgeCode() != null ? sec.getUnlockBadgeCode().toUpperCase() : "";
                if (req.isEmpty() || !earnedBadges.contains(req)) {
                    missing.add("BADGE_REQUIRED:" + req);
                }
            }
            case "CHALLENGE" -> {
                UUID reqCh = sec.getUnlockChallengeId();
                if (reqCh == null || !submissionRepository.existsByCourseIdAndChallengeIdAndStudentUserIdAndStatus(
                        courseId, reqCh, studentUserId, SubmissionStatus.PASSED)) {
                    missing.add("CHALLENGE_REQUIRED:" + (reqCh != null ? reqCh : ""));
                }
            }
            case "DATE" -> {
                if (sec.getUnlockDate() != null && now.isBefore(sec.getUnlockDate())) {
                    missing.add("DATE_REQUIRED:" + sec.getUnlockDate());
                }
            }
            case "COMPOSITE_ALL" -> {
                JsonNode rules = sec.getUnlockRulesJson();
                if (rules != null && rules.isArray()) {
                    for (JsonNode r : rules) {
                        String t = r.path("type").asText("").toUpperCase();
                        switch (t) {
                            case "XP_THRESHOLD" -> {
                                int xp = r.path("value").asInt(sec.getUnlockXpThreshold());
                                if (studentXp < xp) missing.add("XP_REQUIRED:" + xp);
                            }
                            case "BADGE" -> {
                                String b = r.path("badgeCode").asText("").toUpperCase();
                                if (b.isEmpty() || !earnedBadges.contains(b)) missing.add("BADGE_REQUIRED:" + b);
                            }
                            case "CHALLENGE" -> {
                                String chStr = r.path("challengeId").asText("");
                                if (chStr.isEmpty() || !submissionRepository.existsByCourseIdAndChallengeIdAndStudentUserIdAndStatus(
                                        courseId, UUID.fromString(chStr), studentUserId, SubmissionStatus.PASSED)) {
                                    missing.add("CHALLENGE_REQUIRED:" + chStr);
                                }
                            }
                            case "DATE" -> {
                                String dStr = r.path("unlockDate").asText("");
                                if (!dStr.isEmpty() && now.isBefore(Instant.parse(dStr))) {
                                    missing.add("DATE_REQUIRED:" + dStr);
                                }
                            }
                            default -> {
                            }
                        }
                    }
                }
            }
            default -> {
            }
        }
    }

    private String normalizeRuleType(String raw) {
        String norm = raw == null || raw.isBlank() ? "XP_THRESHOLD" : raw.trim().toUpperCase();
        if (!ALLOWED_UNLOCK_RULES.contains(norm)) {
            throw DomainException.badRequest("INVALID_UNLOCK_RULE", "Tipo de regla invalido: " + norm);
        }
        return norm;
    }

    private RoadmapSectionView toSectionView(
            RoadmapSectionEntity sec,
            boolean unlocked,
            List<String> missingConditions,
            List<RoadmapNodeView> nodes
    ) {
        JsonNode rules = sec.getUnlockRulesJson() != null ? sec.getUnlockRulesJson() : objectMapper.createArrayNode();
        return new RoadmapSectionView(
                sec.getId(),
                sec.getTitle(),
                sec.getDescription(),
                sec.getOrderIndex(),
                sec.getUnlockXpThreshold(),
                unlocked,
                unlocked ? "AVAILABLE" : "LOCKED",
                unlocked ? nodes : List.of(),
                sec.getPosX(),
                sec.getPosY(),
                sec.getUnlockRuleType() != null ? sec.getUnlockRuleType() : "XP_THRESHOLD",
                sec.getUnlockBadgeCode(),
                sec.getUnlockChallengeId(),
                sec.getUnlockDate(),
                rules,
                missingConditions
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

    public record RoadmapNodeView(UUID id, UUID challengeId, String title, int orderIndex, boolean mandatory, double posX, double posY) {
        public static RoadmapNodeView from(RoadmapNodeEntity entity) {
            return new RoadmapNodeView(
                    entity.getId(),
                    entity.getChallengeId(),
                    entity.getTitle(),
                    entity.getOrderIndex(),
                    entity.isMandatory(),
                    entity.getPosX(),
                    entity.getPosY()
            );
        }
    }

    public record RoadmapEdgeView(UUID id, UUID sourceSectionId, UUID targetSectionId) {
        public static RoadmapEdgeView from(RoadmapEdgeEntity e) {
            return new RoadmapEdgeView(e.getId(), e.getSourceSectionId(), e.getTargetSectionId());
        }
    }

    public record UnlockRuleInput(
            String unlockRuleType,
            String unlockBadgeCode,
            UUID unlockChallengeId,
            Instant unlockDate,
            JsonNode unlockRules
    ) {
    }

    public record SectionPositionInput(UUID sectionId, double posX, double posY) {
    }

    public record EdgeInput(UUID sourceSectionId, UUID targetSectionId) {
    }

    public record LayoutUpdateCommand(List<SectionPositionInput> sectionPositions, List<EdgeInput> edges) {
    }

    public record RoadmapSectionView(
            UUID id,
            String title,
            String description,
            int orderIndex,
            int unlockXpThreshold,
            boolean unlocked,
            String status,
            List<RoadmapNodeView> nodes,
            double posX,
            double posY,
            String unlockRuleType,
            String unlockBadgeCode,
            UUID unlockChallengeId,
            Instant unlockDate,
            JsonNode unlockRules,
            List<String> missingConditions
    ) {
    }

    public record CourseRoadmapView(
            UUID courseId,
            String title,
            CourseStatus courseStatus,
            boolean readOnly,
            int studentXp,
            List<RoadmapSectionView> sections,
            List<RoadmapEdgeView> edges
    ) {
    }
}
