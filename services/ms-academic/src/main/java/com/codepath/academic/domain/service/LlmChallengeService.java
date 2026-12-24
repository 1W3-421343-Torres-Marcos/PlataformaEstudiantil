package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.ChallengeDifficulty;
import com.codepath.academic.domain.model.ChallengeEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.repository.ChallengeRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.infrastructure.client.AiChallengeGeneratorClient;
import com.codepath.academic.infrastructure.client.AiChallengeGeneratorClient.GeneratedChallengePayload;
import com.codepath.academic.security.AuthenticatedUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Orquesta desafios personalizados generados por LLM (RF-DES-05, PAR-02).
 * Solo otorgan XP acotada (via evento challenge.completed con is_llm_generated=true), 0 monedas y sin vidas.
 */
@Service
public class LlmChallengeService {

    private final CourseRepository courseRepository;
    private final ChallengeRepository challengeRepository;
    private final EnrollmentService enrollmentService;
    private final GuidedTourService guidedTourService;
    private final AiChallengeGeneratorClient generatorClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public LlmChallengeService(
            CourseRepository courseRepository,
            ChallengeRepository challengeRepository,
            EnrollmentService enrollmentService,
            GuidedTourService guidedTourService,
            AiChallengeGeneratorClient generatorClient,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.courseRepository = courseRepository;
        this.challengeRepository = challengeRepository;
        this.enrollmentService = enrollmentService;
        this.guidedTourService = guidedTourService;
        this.generatorClient = generatorClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public LlmChallengeView generate(UUID courseId, GenerateCommand command, AuthenticatedUser actor) {
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (course.getStatus() != CourseStatus.ACTIVE) {
            throw DomainException.conflict("COURSE_NOT_ACTIVE", "Solo se pueden generar practicas LLM en cursos activos.");
        }
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        guidedTourService.assertTourCompletedForOperation(actor);

        ChallengeDifficulty difficulty = command.difficulty() != null ? command.difficulty() : ChallengeDifficulty.BASICO;
        String aiDiff = switch (difficulty) {
            case BASICO -> "EASY";
            case MEDIO -> "MEDIUM";
            case AVANZADO -> "HARD";
        };
        String language = command.language() != null && !command.language().isBlank()
                ? command.language().trim().toLowerCase()
                : "python";
        int languageId = switch (language) {
            case "javascript" -> 63;
            case "java" -> 62;
            default -> 71; // Python 3
        };

        GeneratedChallengePayload generated;
        try {
            generated = generatorClient.generate(courseId, actor.userId(), command.topic().trim(), aiDiff, language);
        } catch (Exception ex) {
            throw DomainException.conflict("AI_GENERATOR_UNAVAILABLE",
                    "No se pudo generar el desafio en este momento: " + ex.getMessage());
        }

        ObjectNode meta = objectMapper.createObjectNode();
        meta.put("courseId", courseId.toString());
        meta.put("topic", command.topic().trim());
        meta.put("language", language);
        meta.put("modelUsed", generated.modelUsed() != null ? generated.modelUsed() : "mock");
        meta.put("generationId", generated.generationId() != null ? generated.generationId() : "");
        ArrayNode hintsArr = meta.putArray("hints");
        if (generated.hints() != null) {
            generated.hints().forEach(hintsArr::add);
        }

        ArrayNode testCases = objectMapper.createArrayNode();
        ObjectNode tc = testCases.addObject();
        tc.put("stdin", generated.testInput() != null ? generated.testInput() : "");
        tc.put("expectedOutput", generated.expectedOutput() != null ? generated.expectedOutput() : "");

        ChallengeEntity saved = challengeRepository.save(ChallengeEntity.createLlmGenerated(
                actor.userId(),
                generated.title(),
                generated.statement(),
                difficulty,
                languageId,
                generated.starterCode() != null ? generated.starterCode() : "",
                meta,
                testCases,
                clock.instant()
        ));

        return toView(saved, courseId);
    }

    @Transactional(readOnly = true)
    public List<LlmChallengeView> listMine(UUID courseId, AuthenticatedUser actor) {
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        return challengeRepository
                .findByLlmGeneratedTrueAndOwnerStudentUserIdAndActiveTrueOrderByCreatedAtDesc(actor.userId())
                .stream()
                .filter(c -> courseId.toString().equals(c.getTheoreticalConfig().path("courseId").asText("")))
                .map(c -> toView(c, courseId))
                .toList();
    }

    private LlmChallengeView toView(ChallengeEntity c, UUID courseId) {
        JsonNode meta = c.getTheoreticalConfig();
        List<String> hints = new ArrayList<>();
        if (meta != null && meta.has("hints") && meta.get("hints").isArray()) {
            meta.get("hints").forEach(h -> hints.add(h.asText()));
        }
        return new LlmChallengeView(
                c.getId(),
                courseId,
                c.getTitle(),
                c.getStatementMd(),
                c.getDifficulty(),
                c.getLanguageId(),
                meta != null ? meta.path("language").asText("python") : "python",
                c.getStarterCode(),
                hints,
                meta != null ? meta.path("modelUsed").asText("") : "",
                true
        );
    }

    public record GenerateCommand(String topic, ChallengeDifficulty difficulty, String language) {
    }

    public record LlmChallengeView(
            UUID id,
            UUID courseId,
            String title,
            String statementMd,
            ChallengeDifficulty difficulty,
            Integer languageId,
            String language,
            String starterCode,
            List<String> hints,
            String modelUsed,
            boolean isLlmGenerated
    ) {
    }
}
