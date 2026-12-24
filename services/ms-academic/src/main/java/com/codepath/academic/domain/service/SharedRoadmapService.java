package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.RoadmapNodeEntity;
import com.codepath.academic.domain.model.RoadmapSectionEntity;
import com.codepath.academic.domain.model.SharedRoadmapTemplateEntity;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.RoadmapNodeRepository;
import com.codepath.academic.domain.repository.RoadmapSectionRepository;
import com.codepath.academic.domain.repository.SharedRoadmapTemplateRepository;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Repositorio moderado de roadmaps compartidos entre profesores (RF-CUR-03).
 * Solo plantillas APPROVED pueden importarse en otros cursos.
 */
@Service
public class SharedRoadmapService {

    private final SharedRoadmapTemplateRepository templateRepository;
    private final CourseRepository courseRepository;
    private final RoadmapSectionRepository sectionRepository;
    private final RoadmapNodeRepository nodeRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public SharedRoadmapService(
            SharedRoadmapTemplateRepository templateRepository,
            CourseRepository courseRepository,
            RoadmapSectionRepository sectionRepository,
            RoadmapNodeRepository nodeRepository,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.templateRepository = templateRepository;
        this.courseRepository = courseRepository;
        this.sectionRepository = sectionRepository;
        this.nodeRepository = nodeRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public SharedRoadmapView propose(UUID sourceCourseId, String title, String description, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN && actor.role() != Role.PROFESOR) {
            throw DomainException.forbidden("STAFF_ROLE_REQUIRED", "Solo PROFESOR o ADMIN pueden proponer roadmaps.");
        }
        CourseEntity source = courseRepository.findById(sourceCourseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso origen no encontrado."));
        if (actor.role() == Role.PROFESOR && !source.getProfessorId().equals(actor.userId())) {
            throw DomainException.forbidden("NOT_COURSE_OWNER", "Solo puedes proponer roadmaps de tus propios cursos.");
        }

        List<RoadmapSectionEntity> sections = sectionRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAsc(sourceCourseId);
        ArrayNode snapshot = objectMapper.createArrayNode();
        for (RoadmapSectionEntity sec : sections) {
            ObjectNode secNode = snapshot.addObject();
            secNode.put("title", sec.getTitle());
            secNode.put("description", sec.getDescription() != null ? sec.getDescription() : "");
            secNode.put("orderIndex", sec.getOrderIndex());
            secNode.put("unlockXpThreshold", sec.getUnlockXpThreshold());
            ArrayNode nodesArr = secNode.putArray("nodes");
            for (RoadmapNodeEntity node : nodeRepository.findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(List.of(sec.getId()))) {
                ObjectNode n = nodesArr.addObject();
                n.put("title", node.getTitle());
                n.put("orderIndex", node.getOrderIndex());
                n.put("mandatory", node.isMandatory());
                if (node.getChallengeId() != null) {
                    n.put("challengeId", node.getChallengeId().toString());
                }
            }
        }

        SharedRoadmapTemplateEntity saved = templateRepository.save(SharedRoadmapTemplateEntity.propose(
                sourceCourseId, actor.userId(), title, description, snapshot, clock.instant()
        ));
        return SharedRoadmapView.from(saved);
    }

    @Transactional(readOnly = true)
    public List<SharedRoadmapView> list(AuthenticatedUser actor, boolean includePending) {
        if (actor.role() == Role.ADMIN && includePending) {
            return templateRepository.findByActiveTrueOrderByCreatedAtDesc().stream()
                    .map(SharedRoadmapView::from).toList();
        }
        return templateRepository.findByStatusAndActiveTrueOrderByCreatedAtDesc("APPROVED").stream()
                .map(SharedRoadmapView::from).toList();
    }

    @Transactional
    public SharedRoadmapView moderate(UUID templateId, String decision, String note, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Solo ADMIN puede moderar roadmaps compartidos.");
        }
        String normalized = decision != null ? decision.trim().toUpperCase() : "";
        if (!"APPROVED".equals(normalized) && !"REJECTED".equals(normalized)) {
            throw DomainException.badRequest("INVALID_MODERATION_DECISION", "La decision debe ser APPROVED o REJECTED.");
        }
        SharedRoadmapTemplateEntity template = templateRepository.findByIdAndActiveTrue(templateId)
                .orElseThrow(() -> DomainException.notFound("SHARED_ROADMAP_NOT_FOUND", "Plantilla compartida no encontrada."));
        template.moderate(normalized, note, actor.userId(), clock.instant());
        return SharedRoadmapView.from(templateRepository.save(template));
    }

    @Transactional
    public int importIntoCourse(UUID templateId, UUID targetCourseId, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN && actor.role() != Role.PROFESOR) {
            throw DomainException.forbidden("STAFF_ROLE_REQUIRED", "Solo PROFESOR o ADMIN pueden importar roadmaps.");
        }
        SharedRoadmapTemplateEntity template = templateRepository.findByIdAndActiveTrue(templateId)
                .orElseThrow(() -> DomainException.notFound("SHARED_ROADMAP_NOT_FOUND", "Plantilla compartida no encontrada."));
        if (!"APPROVED".equals(template.getStatus())) {
            throw DomainException.forbidden("SHARED_ROADMAP_NOT_APPROVED",
                    "Solo se pueden importar roadmaps aprobados por moderacion ADMIN.");
        }
        CourseEntity target = courseRepository.findById(targetCourseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso destino no encontrado."));
        if (target.getStatus() == CourseStatus.ARCHIVED) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso destino esta archivado.");
        }
        if (actor.role() == Role.PROFESOR && !target.getProfessorId().equals(actor.userId())) {
            throw DomainException.forbidden("NOT_COURSE_OWNER", "Solo puedes importar roadmaps a tus propios cursos.");
        }

        int baseIndex = sectionRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAsc(targetCourseId).size();
        Instant now = clock.instant();
        int importedSections = 0;
        JsonNode arr = template.getSnapshotJson();
        if (arr != null && arr.isArray()) {
            for (JsonNode secNode : arr) {
                RoadmapSectionEntity sec = sectionRepository.save(RoadmapSectionEntity.create(
                        targetCourseId,
                        secNode.path("title").asText("Seccion"),
                        secNode.path("description").asText(""),
                        baseIndex + importedSections,
                        secNode.path("unlockXpThreshold").asInt(0),
                        now
                ));
                JsonNode nodes = secNode.path("nodes");
                if (nodes.isArray()) {
                    for (JsonNode n : nodes) {
                        UUID chId = n.hasNonNull("challengeId") ? UUID.fromString(n.get("challengeId").asText()) : null;
                        nodeRepository.save(RoadmapNodeEntity.create(
                                sec.getId(),
                                chId,
                                n.path("title").asText("Nodo"),
                                n.path("orderIndex").asInt(0),
                                n.path("mandatory").asBoolean(false),
                                now
                        ));
                    }
                }
                importedSections++;
            }
        }
        return importedSections;
    }

    public record SharedRoadmapView(
            UUID id,
            UUID sourceCourseId,
            UUID proposedBy,
            String title,
            String description,
            String status,
            String moderationNote,
            Instant moderatedAt,
            int sectionCount,
            Instant createdAt
    ) {
        public static SharedRoadmapView from(SharedRoadmapTemplateEntity e) {
            int count = e.getSnapshotJson() != null && e.getSnapshotJson().isArray()
                    ? e.getSnapshotJson().size() : 0;
            return new SharedRoadmapView(
                    e.getId(), e.getSourceCourseId(), e.getProposedBy(),
                    e.getTitle(), e.getDescription(), e.getStatus(),
                    e.getModerationNote(), e.getModeratedAt(), count, e.getCreatedAt()
            );
        }
    }
}
