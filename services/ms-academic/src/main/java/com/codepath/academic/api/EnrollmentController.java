package com.codepath.academic.api;

import com.codepath.academic.domain.service.EnrollmentService;
import com.codepath.academic.domain.service.EnrollmentService.EnrollmentView;
import com.codepath.academic.domain.service.EnrollmentService.StudentCourseEnrollmentView;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;

    public EnrollmentController(EnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    @PostMapping("/enrollments/join")
    public EnrollmentView joinByInviteCode(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody JoinRequest request
    ) {
        return enrollmentService.joinByInviteCode(actor, request.inviteCode());
    }

    @GetMapping("/enrollments/mine")
    public List<StudentCourseEnrollmentView> listMyEnrollments(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return enrollmentService.listMyEnrollments(actor);
    }

    @GetMapping("/courses/{courseId}/access-check")
    public EnrollmentView checkAccess(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return enrollmentService.assertStudentHasCourseAccess(courseId, actor);
    }

    @GetMapping("/courses/{courseId}/enrollments/pending")
    public List<EnrollmentView> listPending(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return enrollmentService.listPendingEnrollments(courseId, actor);
    }

    @PostMapping("/courses/{courseId}/enrollments/{enrollmentId}/approve-roster")
    public EnrollmentView approveByAddingToRoster(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID enrollmentId
    ) {
        return enrollmentService.approvePendingByAddingToRoster(courseId, enrollmentId, actor);
    }

    @PostMapping("/courses/{courseId}/enrollments/{enrollmentId}/exception")
    public EnrollmentView grantException(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID enrollmentId,
            @RequestBody ExceptionRequest request
    ) {
        return enrollmentService.grantAuditedException(courseId, enrollmentId, request != null ? request.reason() : null, actor);
    }

    @GetMapping("/admin/roster-exceptions")
    public List<EnrollmentView> listAllAuditedExceptions(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return enrollmentService.listAllAuditedExceptions(actor);
    }

    public record JoinRequest(@NotBlank String inviteCode) {
    }

    public record ExceptionRequest(String reason) {
    }
}
