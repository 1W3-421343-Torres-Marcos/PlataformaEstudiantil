package com.codepath.academic.api;

import com.codepath.academic.domain.service.CourseAdditionalTourService;
import com.codepath.academic.domain.service.CourseAdditionalTourService.CourseAdditionalTourView;
import com.codepath.academic.domain.service.CourseAdditionalTourService.UpsertTourCommand;
import com.codepath.academic.domain.service.GuidedTourService;
import com.codepath.academic.domain.service.GuidedTourService.GuidedTourStatusView;
import com.codepath.academic.domain.service.GuidedTourService.RoleStepValidationResult;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic")
public class GuidedTourController {

    private final GuidedTourService guidedTourService;
    private final CourseAdditionalTourService courseAdditionalTourService;

    public GuidedTourController(
            GuidedTourService guidedTourService,
            CourseAdditionalTourService courseAdditionalTourService
    ) {
        this.guidedTourService = guidedTourService;
        this.courseAdditionalTourService = courseAdditionalTourService;
    }

    @GetMapping("/tours/mandatory/status")
    public ResponseEntity<GuidedTourStatusView> getMandatoryStatus(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(guidedTourService.getStatus(actor));
    }

    @PostMapping("/tours/mandatory/general/complete")
    public ResponseEntity<GuidedTourStatusView> completeGeneral(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(guidedTourService.completeGeneralTour(actor));
    }

    @PostMapping("/tours/mandatory/role/validate-step")
    public ResponseEntity<RoleStepValidationResult> validateRoleStep(
            @RequestBody RoleStepRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(guidedTourService.validateRoleStep(
                request != null ? request.stepKey() : null,
                request != null ? request.input() : Map.of(),
                actor
        ));
    }

    @PostMapping("/tours/mandatory/role/complete")
    public ResponseEntity<GuidedTourStatusView> completeRole(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(guidedTourService.completeRoleTour(actor));
    }

    @PostMapping("/tours/mandatory/redemption/complete")
    public ResponseEntity<GuidedTourStatusView> completeRedemption(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(guidedTourService.completeRedemptionTour(actor));
    }

    @GetMapping("/courses/{courseId}/tours")
    public ResponseEntity<List<CourseAdditionalTourView>> listCourseTours(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(courseAdditionalTourService.listByCourse(courseId, actor));
    }

    @PostMapping("/courses/{courseId}/tours")
    public ResponseEntity<CourseAdditionalTourView> createCourseTour(
            @PathVariable UUID courseId,
            @RequestBody UpsertTourCommand request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(courseAdditionalTourService.create(courseId, request, actor));
    }

    @PutMapping("/courses/{courseId}/tours/{tourId}")
    public ResponseEntity<CourseAdditionalTourView> updateCourseTour(
            @PathVariable UUID courseId,
            @PathVariable UUID tourId,
            @RequestBody UpsertTourCommand request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(courseAdditionalTourService.update(courseId, tourId, request, actor));
    }

    @DeleteMapping("/courses/{courseId}/tours/{tourId}")
    public ResponseEntity<Void> deleteCourseTour(
            @PathVariable UUID courseId,
            @PathVariable UUID tourId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        courseAdditionalTourService.softDelete(courseId, tourId, actor);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/courses/{courseId}/tours/{tourId}/complete")
    public ResponseEntity<CourseAdditionalTourView> completeCourseTour(
            @PathVariable UUID courseId,
            @PathVariable UUID tourId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return ResponseEntity.ok(courseAdditionalTourService.markCompleted(courseId, tourId, actor));
    }

    public record RoleStepRequest(String stepKey, Map<String, Object> input) {
    }
}
