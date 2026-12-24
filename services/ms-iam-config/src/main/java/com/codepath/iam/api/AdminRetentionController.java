package com.codepath.iam.api;

import com.codepath.iam.domain.model.CourseRetentionRecordEntity;
import com.codepath.iam.domain.model.RetentionTombstoneEntity;
import com.codepath.iam.domain.service.RetentionService;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/iam/admin/retention")
public class AdminRetentionController {

    private final RetentionService retentionService;

    public AdminRetentionController(RetentionService retentionService) {
        this.retentionService = retentionService;
    }

    @GetMapping
    public Map<String, List<CourseRetentionRecordEntity>> list(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return Map.of("items", retentionService.listRecords(actor));
    }

    @GetMapping("/tombstones")
    public Map<String, List<RetentionTombstoneEntity>> listTombstones(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return Map.of("items", retentionService.listTombstones(actor));
    }

    @PostMapping("/evaluate")
    public Map<String, Object> evaluateWarnings(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        List<CourseRetentionRecordEntity> due = retentionService.evaluateDueWarnings(actor);
        return Map.of("notifiedCount", due.size(), "items", due);
    }

    @PostMapping("/{courseId}/register-archived")
    public CourseRetentionRecordEntity registerArchived(
            @PathVariable UUID courseId,
            @RequestBody(required = false) RegisterArchivedRequest body,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        Instant archivedAt = body != null ? body.archivedAt() : Instant.now();
        return retentionService.onCourseArchived(courseId, archivedAt);
    }

    @PostMapping("/{courseId}/decide")
    public CourseRetentionRecordEntity decide(
            @PathVariable UUID courseId,
            @Valid @RequestBody DecideRequest body,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return retentionService.decide(courseId, body.decision(), body.extendYears(), body.note(), actor);
    }

    public record RegisterArchivedRequest(Instant archivedAt) {}
    public record DecideRequest(@NotBlank String decision, Integer extendYears, String note) {}
}
