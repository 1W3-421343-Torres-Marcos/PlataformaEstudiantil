package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.ChallengeEntity;
import com.codepath.academic.domain.model.RoadmapEdgeEntity;
import com.codepath.academic.domain.model.RoadmapNodeEntity;
import com.codepath.academic.domain.model.RoadmapSectionEntity;
import com.codepath.academic.domain.repository.ChallengeRepository;
import com.codepath.academic.domain.repository.RoadmapEdgeRepository;
import com.codepath.academic.domain.repository.RoadmapNodeRepository;
import com.codepath.academic.domain.repository.RoadmapSectionRepository;
import com.codepath.academic.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Asistencia de buenas practicas sobre grafos de roadmap (RF-CUR-04..07).
 */
@Service
public class RoadmapBestPracticesService {

    private final RosterService rosterService;
    private final RoadmapSectionRepository sectionRepository;
    private final RoadmapNodeRepository nodeRepository;
    private final RoadmapEdgeRepository edgeRepository;
    private final ChallengeRepository challengeRepository;

    public RoadmapBestPracticesService(
            RosterService rosterService,
            RoadmapSectionRepository sectionRepository,
            RoadmapNodeRepository nodeRepository,
            RoadmapEdgeRepository edgeRepository,
            ChallengeRepository challengeRepository
    ) {
        this.rosterService = rosterService;
        this.sectionRepository = sectionRepository;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.challengeRepository = challengeRepository;
    }

    @Transactional(readOnly = true)
    public List<BestPracticeRecommendation> analyze(UUID courseId, AuthenticatedUser actor) {
        rosterService.findCourseAndAuthorizeManager(courseId, actor);
        List<RoadmapSectionEntity> sections = sectionRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAsc(courseId);
        if (sections.isEmpty()) {
            return List.of(new BestPracticeRecommendation("NO_MANDATORY_CHALLENGES", "WARNING", null, Map.of()));
        }

        List<UUID> sectionIds = sections.stream().map(RoadmapSectionEntity::getId).toList();
        List<RoadmapNodeEntity> allNodes = nodeRepository.findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(sectionIds);
        Map<UUID, List<RoadmapNodeEntity>> nodesBySection = allNodes.stream()
                .collect(Collectors.groupingBy(RoadmapNodeEntity::getSectionId));
        List<RoadmapEdgeEntity> edges = edgeRepository.findByCourseIdAndActiveTrue(courseId);

        Set<UUID> challengeIds = allNodes.stream()
                .map(RoadmapNodeEntity::getChallengeId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ChallengeEntity> challengesById = new HashMap<>();
        if (!challengeIds.isEmpty()) {
            challengeRepository.findAllById(challengeIds).forEach(c -> challengesById.put(c.getId(), c));
        }

        List<BestPracticeRecommendation> tips = new ArrayList<>();
        boolean hasMandatory = allNodes.stream().anyMatch(RoadmapNodeEntity::isMandatory);
        if (!hasMandatory) {
            tips.add(new BestPracticeRecommendation("NO_MANDATORY_CHALLENGES", "WARNING", null, Map.of()));
        }

        Set<UUID> incomingTargets = new HashSet<>();
        Map<UUID, RoadmapSectionEntity> sectionById = new HashMap<>();
        for (RoadmapSectionEntity s : sections) {
            sectionById.put(s.getId(), s);
        }
        for (RoadmapEdgeEntity e : edges) {
            incomingTargets.add(e.getTargetSectionId());
            RoadmapSectionEntity src = sectionById.get(e.getSourceSectionId());
            RoadmapSectionEntity tgt = sectionById.get(e.getTargetSectionId());
            if (src != null && tgt != null
                    && src.getUnlockDate() != null && tgt.getUnlockDate() != null
                    && tgt.getUnlockDate().isBefore(src.getUnlockDate())) {
                tips.add(new BestPracticeRecommendation(
                        "UNLOCK_DATE_UNORDERED", "WARNING", tgt.getId(), Map.of("sourceTitle", src.getTitle())));
            }
        }

        int prevMaxDifficulty = 0;
        for (RoadmapSectionEntity sec : sections) {
            List<RoadmapNodeEntity> nodes = nodesBySection.getOrDefault(sec.getId(), List.of());
            if (nodes.isEmpty()) {
                tips.add(new BestPracticeRecommendation("SECTION_WITHOUT_NODES", "WARNING", sec.getId(), Map.of("title", sec.getTitle())));
            } else if (nodes.size() > 8) {
                tips.add(new BestPracticeRecommendation("EXCESSIVE_NODES_IN_SECTION", "INFO", sec.getId(), Map.of("count", nodes.size())));
            }

            if (sec.getOrderIndex() > 0 && !edges.isEmpty() && !incomingTargets.contains(sec.getId())) {
                tips.add(new BestPracticeRecommendation("ORPHAN_SECTION", "INFO", sec.getId(), Map.of("title", sec.getTitle())));
            }

            if ("XP_THRESHOLD".equals(sec.getUnlockRuleType()) && sec.getUnlockXpThreshold() > 5000 && allNodes.size() < 5) {
                tips.add(new BestPracticeRecommendation("XP_THRESHOLD_UNREACHABLE", "WARNING", sec.getId(), Map.of("threshold", sec.getUnlockXpThreshold())));
            }

            int secMinDiff = Integer.MAX_VALUE;
            int secMaxDiff = 0;
            for (RoadmapNodeEntity n : nodes) {
                if (n.getChallengeId() == null) continue;
                ChallengeEntity ch = challengesById.get(n.getChallengeId());
                if (ch == null) continue;
                int rank = switch (ch.getDifficulty()) {
                    case BASICO -> 1;
                    case MEDIO -> 2;
                    case AVANZADO -> 3;
                };
                secMinDiff = Math.min(secMinDiff, rank);
                secMaxDiff = Math.max(secMaxDiff, rank);
            }
            if (prevMaxDifficulty == 1 && secMinDiff == 3) {
                tips.add(new BestPracticeRecommendation("STEEP_DIFFICULTY_JUMP", "INFO", sec.getId(), Map.of("title", sec.getTitle())));
            }
            if (secMaxDiff > 0) {
                prevMaxDifficulty = secMaxDiff;
            }
        }
        return tips;
    }

    public record BestPracticeRecommendation(
            String code,
            String severity,
            UUID sectionId,
            Map<String, Object> params
    ) {
    }
}
