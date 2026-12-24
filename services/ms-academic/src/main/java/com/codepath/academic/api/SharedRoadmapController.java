package com.codepath.academic.api;

import com.codepath.academic.domain.service.SharedRoadmapService;
import com.codepath.academic.domain.service.SharedRoadmapService.SharedRoadmapView;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic/shared-roadmaps")
public class SharedRoadmapController {

    private final SharedRoadmapService service;

    public SharedRoadmapController(SharedRoadmapService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, List<SharedRoadmapView>> list(
            @RequestParam(defaultValue = "false") boolean includePending,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return Map.of("items", service.list(actor, includePending));
    }

    @PostMapping
    public ResponseEntity<SharedRoadmapView> propose(
            @Valid @RequestBody ProposeRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.propose(request.sourceCourseId(), request.title(), request.description(), actor));
    }

    @PostMapping("/{templateId}/moderate")
    public SharedRoadmapView moderate(
            @PathVariable UUID templateId,
            @Valid @RequestBody ModerateRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return service.moderate(templateId, request.decision(), request.note(), actor);
    }

    @PostMapping("/{templateId}/import")
    public Map<String, Object> importIntoCourse(
            @PathVariable UUID templateId,
            @Valid @RequestBody ImportRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        int sections = service.importIntoCourse(templateId, request.targetCourseId(), actor);
        return Map.of("templateId", templateId, "targetCourseId", request.targetCourseId(), "importedSections", sections);
    }

    public record ProposeRequest(@NotNull UUID sourceCourseId, @NotBlank String title, String description) {}
    public record ModerateRequest(@NotBlank String decision, String note) {}
    public record ImportRequest(@NotNull UUID targetCourseId) {}
}
