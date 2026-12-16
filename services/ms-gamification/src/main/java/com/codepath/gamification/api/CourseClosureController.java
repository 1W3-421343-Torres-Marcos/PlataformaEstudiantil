package com.codepath.gamification.api;

import com.codepath.gamification.domain.service.CourseClosureService;
import com.codepath.gamification.domain.service.CourseClosureService.CourseClosureOverviewView;
import com.codepath.gamification.domain.service.CourseClosureService.StudentFinalResultView;
import com.codepath.gamification.domain.service.CourseClosureService.StudentGradeInput;
import com.codepath.gamification.domain.service.DomainException;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gamification")
public class CourseClosureController {

    private final CourseClosureService courseClosureService;

    public CourseClosureController(CourseClosureService courseClosureService) {
        this.courseClosureService = courseClosureService;
    }

    @GetMapping("/courses/{courseId}/closure")
    public CourseClosureOverviewView getClosureOverview(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return courseClosureService.getClosureOverview(courseId, actor);
    }

    @GetMapping("/courses/{courseId}/my-closure")
    public StudentFinalResultView getMyFinalResult(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return courseClosureService.getMyFinalResult(courseId, actor);
    }

    @PutMapping("/courses/{courseId}/closure")
    public CourseClosureOverviewView confirmClosure(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestBody ConfirmClosureRequest request
    ) {
        return courseClosureService.confirmClosure(
                courseId,
                request != null ? request.grades() : null,
                actor
        );
    }

    @GetMapping("/courses/{courseId}/closure/export")
    public ResponseEntity<?> exportClosure(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestParam(defaultValue = "csv") String format
    ) {
        String normalized = format == null ? "csv" : format.trim().toLowerCase();
        if ("csv".equals(normalized)) {
            byte[] csvBytes = courseClosureService.exportClosureCsv(courseId, actor);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
            headers.setContentDisposition(ContentDisposition.attachment()
                    .filename("closure-" + courseId + ".csv", StandardCharsets.UTF_8)
                    .build());
            return ResponseEntity.ok().headers(headers).body(csvBytes);
        }
        if ("json".equals(normalized)) {
            return ResponseEntity.ok(courseClosureService.getClosureOverview(courseId, actor));
        }
        throw DomainException.badRequest("UNSUPPORTED_EXPORT_FORMAT",
                "Formato de exportacion no soportado: " + format + ". Use csv o json.");
    }

    @GetMapping("/internal/courses/{courseId}/closure-status")
    public ClosureStatusResponse getInternalClosureStatus(@PathVariable UUID courseId) {
        return new ClosureStatusResponse(courseClosureService.isClosureConfirmed(courseId));
    }

    public record ConfirmClosureRequest(List<StudentGradeInput> grades) {
    }

    public record ClosureStatusResponse(boolean confirmed) {
    }
}
