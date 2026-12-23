package com.codepath.academic.api;

import com.codepath.academic.domain.service.RoadmapBestPracticesService;
import com.codepath.academic.domain.service.RoadmapBestPracticesService.BestPracticeRecommendation;
import com.codepath.academic.domain.service.RoadmapService;
import com.codepath.academic.domain.service.RoadmapService.CourseRoadmapView;
import com.codepath.academic.domain.service.RoadmapService.LayoutUpdateCommand;
import com.codepath.academic.domain.service.RoadmapService.RoadmapNodeView;
import com.codepath.academic.domain.service.RoadmapService.RoadmapSectionView;
import com.codepath.academic.domain.service.RoadmapService.UnlockRuleInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic/courses/{courseId}/roadmap")
public class RoadmapController {

    private final RoadmapService roadmapService;
    private final RoadmapBestPracticesService bestPracticesService;

    public RoadmapController(RoadmapService roadmapService, RoadmapBestPracticesService bestPracticesService) {
        this.roadmapService = roadmapService;
        this.bestPracticesService = bestPracticesService;
    }

    @GetMapping
    public CourseRoadmapView getRoadmap(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return roadmapService.getCourseRoadmap(courseId, actor);
    }

    @PostMapping("/sections")
    public ResponseEntity<RoadmapSectionView> addSection(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @Valid @RequestBody CreateSectionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roadmapService.addSection(
                courseId,
                request.title(),
                request.description(),
                request.orderIndex(),
                request.unlockXpThreshold(),
                actor
        ));
    }

    @PutMapping("/layout")
    public CourseRoadmapView updateLayout(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestBody LayoutUpdateCommand request
    ) {
        return roadmapService.updateLayout(courseId, request, actor);
    }

    @GetMapping("/best-practices")
    public List<BestPracticeRecommendation> getBestPractices(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return bestPracticesService.analyze(courseId, actor);
    }

    @PutMapping("/sections/{sectionId}")
    public RoadmapSectionView updateSection(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID sectionId,
            @Valid @RequestBody UpdateSectionRequest request
    ) {
        UnlockRuleInput rule = request.unlockRuleType() != null
                ? new UnlockRuleInput(
                        request.unlockRuleType(),
                        request.unlockBadgeCode(),
                        request.unlockChallengeId(),
                        request.unlockDate(),
                        request.unlockRules())
                : null;
        return roadmapService.updateSection(
                courseId,
                sectionId,
                request.title(),
                request.description(),
                request.unlockXpThreshold(),
                rule,
                actor
        );
    }

    @DeleteMapping("/sections/{sectionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivateSection(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID sectionId
    ) {
        roadmapService.deactivateSection(courseId, sectionId, actor);
    }

    @PostMapping("/sections/{sectionId}/nodes")
    public ResponseEntity<RoadmapNodeView> addNode(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID sectionId,
            @Valid @RequestBody CreateNodeRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roadmapService.addNode(
                courseId,
                sectionId,
                request.challengeId(),
                request.title(),
                request.orderIndex(),
                request.mandatory(),
                request.notificationMessage(),
                actor
        ));
    }

    @DeleteMapping("/sections/{sectionId}/nodes/{nodeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivateNode(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID sectionId,
            @PathVariable UUID nodeId
    ) {
        roadmapService.deactivateNode(courseId, sectionId, nodeId, actor);
    }

    public record CreateSectionRequest(
            @NotBlank @Size(max = 200) String title,
            String description,
            @Min(0) int orderIndex,
            @Min(0) Integer unlockXpThreshold
    ) {
    }

    public record UpdateSectionRequest(
            @NotBlank @Size(max = 200) String title,
            String description,
            @Min(0) int unlockXpThreshold,
            String unlockRuleType,
            String unlockBadgeCode,
            UUID unlockChallengeId,
            Instant unlockDate,
            JsonNode unlockRules
    ) {
    }

    public record CreateNodeRequest(
            UUID challengeId,
            @NotBlank @Size(max = 200) String title,
            @Min(0) int orderIndex,
            boolean mandatory,
            @Size(max = 280) String notificationMessage
    ) {
        public CreateNodeRequest(UUID challengeId, String title, int orderIndex, boolean mandatory) {
            this(challengeId, title, orderIndex, mandatory, null);
        }
    }
}
