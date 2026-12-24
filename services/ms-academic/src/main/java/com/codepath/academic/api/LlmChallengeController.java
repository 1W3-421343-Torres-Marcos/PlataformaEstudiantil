package com.codepath.academic.api;

import com.codepath.academic.domain.model.ChallengeDifficulty;
import com.codepath.academic.domain.service.LlmChallengeService;
import com.codepath.academic.domain.service.LlmChallengeService.GenerateCommand;
import com.codepath.academic.domain.service.LlmChallengeService.LlmChallengeView;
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
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic/courses/{courseId}/llm-challenges")
public class LlmChallengeController {

    private final LlmChallengeService llmChallengeService;

    public LlmChallengeController(LlmChallengeService llmChallengeService) {
        this.llmChallengeService = llmChallengeService;
    }

    @PostMapping("/generate")
    public ResponseEntity<LlmChallengeView> generate(
            @PathVariable UUID courseId,
            @Valid @RequestBody GenerateRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        LlmChallengeView view = llmChallengeService.generate(
                courseId,
                new GenerateCommand(request.topic(), request.difficulty(), request.language()),
                actor
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @GetMapping("/mine")
    public Map<String, List<LlmChallengeView>> listMine(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return Map.of("items", llmChallengeService.listMine(courseId, actor));
    }

    public record GenerateRequest(
            @NotBlank @Size(min = 2, max = 200) String topic,
            ChallengeDifficulty difficulty,
            String language
    ) {
    }
}
