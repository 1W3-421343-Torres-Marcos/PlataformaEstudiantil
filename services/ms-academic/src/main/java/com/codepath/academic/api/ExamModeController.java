package com.codepath.academic.api;

import com.codepath.academic.domain.service.ExamModeService;
import com.codepath.academic.domain.service.ExamModeService.CreateExamCommand;
import com.codepath.academic.domain.service.ExamModeService.ExamView;
import com.codepath.academic.domain.service.SubmissionService.SubmissionView;
import com.codepath.academic.domain.service.SubmissionService.SubmitCommand;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic/courses/{courseId}/exams")
public class ExamModeController {

    private final ExamModeService examModeService;

    public ExamModeController(ExamModeService examModeService) {
        this.examModeService = examModeService;
    }

    @GetMapping
    public Map<String, List<ExamView>> list(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return Map.of("items", examModeService.list(courseId, actor));
    }

    @PostMapping
    public ResponseEntity<ExamView> create(
            @PathVariable UUID courseId,
            @Valid @RequestBody CreateExamRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        ExamView created = examModeService.create(
                courseId,
                new CreateExamCommand(
                        request.title(),
                        request.description(),
                        request.startsAt(),
                        request.endsAt(),
                        request.challengeIds()
                ),
                actor
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{examId}/challenges/{challengeId}/submit")
    public SubmissionView submit(
            @PathVariable UUID courseId,
            @PathVariable UUID examId,
            @PathVariable UUID challengeId,
            @RequestBody ExamSubmitRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return examModeService.submitExamChallenge(
                courseId,
                examId,
                challengeId,
                new SubmitCommand(request.sourceCode(), request.languageId(), request.theoreticalAnswer()),
                actor
        );
    }

    public record CreateExamRequest(
            @NotBlank String title,
            String description,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt,
            List<UUID> challengeIds
    ) {}

    public record ExamSubmitRequest(String sourceCode, Integer languageId, JsonNode theoreticalAnswer) {}
}
