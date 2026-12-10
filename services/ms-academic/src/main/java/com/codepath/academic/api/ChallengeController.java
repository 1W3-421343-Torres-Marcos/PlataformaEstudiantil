package com.codepath.academic.api;

import com.codepath.academic.domain.model.ChallengeCategory;
import com.codepath.academic.domain.model.ChallengeDifficulty;
import com.codepath.academic.domain.service.ChallengeService;
import com.codepath.academic.domain.service.ChallengeService.ChallengeView;
import com.codepath.academic.domain.service.ChallengeService.CreateChallengeCommand;
import com.codepath.academic.domain.service.ChallengeService.UpdateChallengeCommand;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic/challenges")
public class ChallengeController {

    private final ChallengeService challengeService;

    public ChallengeController(ChallengeService challengeService) {
        this.challengeService = challengeService;
    }

    @GetMapping
    public List<ChallengeView> listChallenges() {
        return challengeService.listChallenges();
    }

    @GetMapping("/{challengeId}")
    public ChallengeView getChallenge(@PathVariable UUID challengeId) {
        return challengeService.getChallenge(challengeId);
    }

    @PostMapping
    public ResponseEntity<ChallengeView> createChallenge(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody CreateChallengeRequest request
    ) {
        ChallengeView created = challengeService.createChallenge(actor, new CreateChallengeCommand(
                request.title(),
                request.statementMd(),
                request.category(),
                request.subtype(),
                request.difficulty(),
                request.mandatory(),
                request.maxRetries(),
                request.languageId(),
                request.starterCode(),
                request.theoreticalConfig(),
                request.testCases(),
                request.lifeRecoveryPool()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{challengeId}")
    public ChallengeView updateChallenge(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID challengeId,
            @Valid @RequestBody UpdateChallengeRequest request
    ) {
        return challengeService.updateChallenge(challengeId, actor, new UpdateChallengeCommand(
                request.title(),
                request.statementMd(),
                request.difficulty(),
                request.mandatory(),
                request.maxRetries(),
                request.languageId(),
                request.starterCode(),
                request.theoreticalConfig(),
                request.testCases(),
                request.lifeRecoveryPool()
        ));
    }

    @DeleteMapping("/{challengeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivateChallenge(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID challengeId
    ) {
        challengeService.deactivateChallenge(challengeId, actor);
    }

    public record CreateChallengeRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank String statementMd,
            @NotNull ChallengeCategory category,
            @NotBlank String subtype,
            @NotNull ChallengeDifficulty difficulty,
            boolean mandatory,
            Integer maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool
    ) {
    }

    public record UpdateChallengeRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank String statementMd,
            @NotNull ChallengeDifficulty difficulty,
            boolean mandatory,
            Integer maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool
    ) {
    }
}
