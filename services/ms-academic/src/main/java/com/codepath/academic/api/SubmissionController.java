package com.codepath.academic.api;

import com.codepath.academic.domain.service.SubmissionService;
import com.codepath.academic.domain.service.SubmissionService.SubmissionView;
import com.codepath.academic.domain.service.SubmissionService.SubmitCommand;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.JsonNode;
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
@RequestMapping("/api/v1/academic/courses/{courseId}/challenges/{challengeId}")
public class SubmissionController {

    private final SubmissionService submissionService;

    public SubmissionController(SubmissionService submissionService) {
        this.submissionService = submissionService;
    }

    @PostMapping("/submit")
    public SubmissionView submit(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID challengeId,
            @RequestBody SubmitRequest request
    ) {
        return submissionService.submit(
                courseId,
                challengeId,
                new SubmitCommand(request.sourceCode(), request.languageId(), request.theoreticalAnswer()),
                actor
        );
    }

    @GetMapping("/submissions/mine")
    public List<SubmissionView> listMySubmissions(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID challengeId
    ) {
        return submissionService.listMySubmissions(courseId, challengeId, actor);
    }

    public record SubmitRequest(String sourceCode, Integer languageId, JsonNode theoreticalAnswer) {
    }
}
