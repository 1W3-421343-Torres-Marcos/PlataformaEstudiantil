package com.codepath.academic.api;

import com.codepath.academic.domain.service.ChallengeService.ChallengeView;
import com.codepath.academic.domain.service.LifeRecoveryService;
import com.codepath.academic.domain.service.SubmissionService.SubmissionView;
import com.codepath.academic.domain.service.SubmissionService.SubmitCommand;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic/courses/{courseId}/life-recovery")
public class LifeRecoveryController {

    private final LifeRecoveryService lifeRecoveryService;

    public LifeRecoveryController(LifeRecoveryService lifeRecoveryService) {
        this.lifeRecoveryService = lifeRecoveryService;
    }

    @PostMapping("/next")
    public ChallengeView nextRecoveryChallenge(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return lifeRecoveryService.nextRecoveryChallenge(courseId, actor);
    }

    @PostMapping("/submit")
    public SubmissionView submitRecovery(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestBody SubmissionController.SubmitRequest request
    ) {
        return lifeRecoveryService.submitRecovery(
                courseId,
                new SubmitCommand(request.sourceCode(), request.languageId(), request.theoreticalAnswer()),
                actor
        );
    }
}
