package com.codepath.academic.api;

import com.codepath.academic.domain.service.CourseLifecycleService;
import com.codepath.academic.domain.service.CourseLifecycleService.CourseTemplateView;
import com.codepath.academic.domain.service.CourseLifecycleService.ResyncResult;
import com.codepath.academic.domain.service.RosterService.CourseView;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic")
public class CourseLifecycleController {

    private final CourseLifecycleService lifecycleService;

    public CourseLifecycleController(CourseLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    @GetMapping("/templates")
    public List<CourseTemplateView> listTemplates() {
        return lifecycleService.listTemplates();
    }

    @PostMapping("/courses/from-template")
    public ResponseEntity<CourseView> createFromTemplate(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody CreateFromTemplateRequest request
    ) {
        CourseView created = lifecycleService.createFromTemplate(
                actor,
                request.templateCode(),
                request.code(),
                request.title(),
                request.description()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/courses/{courseId}/activate")
    public CourseView activate(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return lifecycleService.activateCourse(courseId, actor);
    }

    @PostMapping("/courses/{courseId}/archive")
    public CourseView archive(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return lifecycleService.archiveCourse(courseId, actor);
    }

    @PutMapping("/courses/{courseId}/schedule")
    public CourseView updateSchedule(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestBody UpdateScheduleRequest request
    ) {
        return lifecycleService.updateCourseSchedule(courseId, request.plannedStartDate(), actor);
    }

    @PostMapping("/admin/courses/{courseId}/resync-gamification")
    public ResyncResult resyncGamification(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return lifecycleService.resyncGamification(courseId, actor);
    }

    public record CreateFromTemplateRequest(
            @NotBlank @Size(max = 64) String templateCode,
            @Size(max = 64) String code,
            @Size(max = 200) String title,
            String description
    ) {
    }

    public record UpdateScheduleRequest(Instant plannedStartDate) {
    }
}
