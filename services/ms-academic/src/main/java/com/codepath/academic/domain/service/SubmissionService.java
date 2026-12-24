package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.ChallengeCategory;
import com.codepath.academic.domain.model.ChallengeEntity;
import com.codepath.academic.domain.model.ChallengeSubmissionEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.RoadmapNodeEntity;
import com.codepath.academic.domain.model.RoadmapSectionEntity;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.model.SubmissionStatus;
import com.codepath.academic.domain.port.CourseXpProjectionUpdater;
import com.codepath.academic.domain.repository.ChallengeRepository;
import com.codepath.academic.domain.repository.ChallengeSubmissionRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.RoadmapNodeRepository;
import com.codepath.academic.domain.repository.RoadmapSectionRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import com.codepath.academic.infrastructure.judge0.Judge0Client;
import com.codepath.academic.infrastructure.judge0.Judge0Client.ExecutionSummary;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Resolucion y evaluacion de entregas en 3 fases para proteger HikariCP:
 * (1) TX corta PENDING -> (2) HTTP Judge0 fuera de @Transactional -> (3) TX corta resultado y evento.
 */
@Service
public class SubmissionService {

    private final CourseRepository courseRepository;
    private final ChallengeRepository challengeRepository;
    private final ChallengeSubmissionRepository submissionRepository;
    private final RoadmapSectionRepository sectionRepository;
    private final RoadmapNodeRepository nodeRepository;
    private final StudentCourseXpRepository xpRepository;
    private final EnrollmentService enrollmentService;
    private final GuidedTourService guidedTourService;
    private final Judge0Client judge0Client;
    private final CourseXpProjectionUpdater xpProjectionUpdater;
    private final AcademicEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final TransactionTemplate txTemplate;

    public SubmissionService(
            CourseRepository courseRepository,
            ChallengeRepository challengeRepository,
            ChallengeSubmissionRepository submissionRepository,
            RoadmapSectionRepository sectionRepository,
            RoadmapNodeRepository nodeRepository,
            StudentCourseXpRepository xpRepository,
            EnrollmentService enrollmentService,
            GuidedTourService guidedTourService,
            Judge0Client judge0Client,
            CourseXpProjectionUpdater xpProjectionUpdater,
            AcademicEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.courseRepository = courseRepository;
        this.challengeRepository = challengeRepository;
        this.submissionRepository = submissionRepository;
        this.sectionRepository = sectionRepository;
        this.nodeRepository = nodeRepository;
        this.xpRepository = xpRepository;
        this.enrollmentService = enrollmentService;
        this.guidedTourService = guidedTourService;
        this.judge0Client = judge0Client;
        this.xpProjectionUpdater = xpProjectionUpdater;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Intencionalmente SIN @Transactional: la llamada HTTP a Judge0 corre fuera de cualquier transaccion DB.
     */
    public SubmissionView submit(UUID courseId, UUID challengeId, SubmitCommand command, AuthenticatedUser actor) {
        return submitInternal(courseId, null, challengeId, command, actor);
    }

    public SubmissionView submitForExam(UUID courseId, UUID examId, UUID challengeId, SubmitCommand command, AuthenticatedUser actor) {
        return submitInternal(courseId, examId, challengeId, command, actor);
    }

    private SubmissionView submitInternal(UUID courseId, UUID examId, UUID challengeId, SubmitCommand command, AuthenticatedUser actor) {
        PendingContext pending = txTemplate.execute(status ->
                createPendingSubmission(courseId, examId, challengeId, command, actor));

        if (pending == null) {
            throw new IllegalStateException("No se pudo iniciar la entrega pendiente.");
        }

        EvaluationOutcome outcome = evaluateOutsideTransaction(pending, command);

        return txTemplate.execute(status ->
                finalizeSubmission(pending, outcome, actor));
    }

    @Transactional(readOnly = true)
    public List<SubmissionView> listMySubmissions(UUID courseId, UUID challengeId, AuthenticatedUser actor) {
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        return submissionRepository
                .findByCourseIdAndChallengeIdAndStudentUserIdOrderByAttemptNumberDesc(courseId, challengeId, actor.userId())
                .stream()
                .map(SubmissionView::from)
                .toList();
    }

    private PendingContext createPendingSubmission(
            UUID courseId,
            UUID examId,
            UUID challengeId,
            SubmitCommand command,
            AuthenticatedUser actor
    ) {
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (course.getStatus() == CourseStatus.ARCHIVED) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso esta archivado y no admite nuevas entregas.");
        }
        if (course.getStatus() != CourseStatus.ACTIVE) {
            throw DomainException.conflict("COURSE_NOT_ACTIVE", "El curso no esta activo para entregas.");
        }

        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        guidedTourService.assertTourCompletedForOperation(actor);

        if (actor.role() == Role.ALUMNO) {
            StudentCourseXpEntity xp = xpRepository
                    .findById(new StudentCourseXpEntity.StudentCourseXpId(courseId, actor.userId()))
                    .orElse(null);
            if (xp != null && xp.isZeroLivesLocked()) {
                throw DomainException.conflict("STUDENT_ZERO_LIVES_LOCKED",
                        "Sin vidas disponibles: debes aprobar un desafio del pool de recuperacion para continuar.");
            }
        }

        ChallengeEntity challenge = challengeRepository.findByIdAndActiveTrue(challengeId)
                .orElseThrow(() -> DomainException.notFound("CHALLENGE_NOT_FOUND", "Desafio no encontrado."));

        if (challenge.isLlmGenerated()) {
            if (actor.role() == Role.ALUMNO && !actor.userId().equals(challenge.getOwnerStudentUserId())) {
                throw DomainException.forbidden("LLM_CHALLENGE_NOT_OWNER",
                        "Este desafio personalizado pertenece a otro alumno.");
            }
        } else if (examId == null) {
            assertSectionUnlockedIfAssigned(course, challengeId, actor);
        }

        Integer effectiveLangId = validateAndResolveLanguageId(challenge, command);

        int attemptNumber = (int) submissionRepository.countByCourseIdAndChallengeIdAndStudentUserId(
                courseId, challengeId, actor.userId()) + 1;
        boolean practiceMode = challenge.isLlmGenerated()
                || submissionRepository.existsByCourseIdAndChallengeIdAndStudentUserIdAndStatus(
                courseId, challengeId, actor.userId(), SubmissionStatus.PASSED);

        ChallengeSubmissionEntity pendingEntity = ChallengeSubmissionEntity.createPending(
                courseId,
                challengeId,
                actor.userId(),
                attemptNumber,
                challenge.getCategory(),
                command.sourceCode(),
                effectiveLangId,
                command.theoreticalAnswer(),
                objectMapper.createObjectNode(),
                clock.instant()
        );
        if (examId != null) {
            pendingEntity.assignExam(examId);
        }
        ChallengeSubmissionEntity saved = submissionRepository.save(pendingEntity);

        return new PendingContext(
                saved.getId(),
                courseId,
                challengeId,
                actor.userId(),
                attemptNumber,
                practiceMode,
                challenge.isLlmGenerated(),
                challenge.getCategory(),
                challenge.getSubtype(),
                challenge.getDifficulty(),
                challenge.isMandatory(),
                challenge.getMaxRetries(),
                effectiveLangId,
                challenge.getTheoreticalConfig(),
                challenge.getTestCases()
        );
    }

    Integer validateAndResolveLanguageId(ChallengeEntity challenge, SubmitCommand command) {
        Integer effectiveLangId = command.languageId() != null ? command.languageId() : challenge.getLanguageId();
        if (challenge.getCategory() == ChallengeCategory.PRACTICAL) {
            if (!StringUtils.hasText(command.sourceCode())) {
                throw DomainException.badRequest("SOURCE_CODE_REQUIRED", "Debe enviar codigo fuente para desafios practicos.");
            }
            if (effectiveLangId == null) {
                throw DomainException.badRequest("LANGUAGE_ID_REQUIRED", "Falta languageId de Judge0.");
            }
        } else if (command.theoreticalAnswer() == null || command.theoreticalAnswer().isNull()) {
            throw DomainException.badRequest("THEORETICAL_ANSWER_REQUIRED", "Debe enviar una respuesta para el desafio teorico.");
        }
        return effectiveLangId;
    }

    EvaluationOutcome evaluateOutsideTransaction(PendingContext ctx, SubmitCommand command) {
        if (ctx.category() == ChallengeCategory.PRACTICAL) {
            ExecutionSummary summary = judge0Client.executeTestCases(ctx.languageId(), command.sourceCode(), ctx.testCases());
            ObjectNode feedback = objectMapper.createObjectNode();
            feedback.set("results", objectMapper.valueToTree(summary.results()));
            SubmissionStatus finalStatus = summary.sandboxError()
                    ? SubmissionStatus.ERROR_SANDBOX
                    : (summary.allPassed() ? SubmissionStatus.PASSED : SubmissionStatus.FAILED);
            return new EvaluationOutcome(
                    finalStatus,
                    summary.passedTests(),
                    summary.totalTests(),
                    summary.maxTimeMs(),
                    summary.maxMemoryKb(),
                    feedback
            );
        }

        boolean passed = evaluateTheoretical(ctx.subtype(), ctx.theoreticalConfig(), command.theoreticalAnswer());
        ObjectNode feedback = objectMapper.createObjectNode();
        feedback.put("subtype", ctx.subtype());
        feedback.put("passed", passed);
        return new EvaluationOutcome(
                passed ? SubmissionStatus.PASSED : SubmissionStatus.FAILED,
                passed ? 1 : 0,
                1,
                0,
                0,
                feedback
        );
    }

    private SubmissionView finalizeSubmission(PendingContext ctx, EvaluationOutcome outcome, AuthenticatedUser actor) {
        ChallengeSubmissionEntity submission = submissionRepository.findById(ctx.submissionId())
                .orElseThrow(() -> new IllegalStateException("Entrega pendiente no encontrada."));

        boolean lifeLost = !ctx.practiceMode()
                && outcome.status() == SubmissionStatus.FAILED
                && ctx.attemptNumber() > ctx.maxRetries();
        submission.complete(
                outcome.status(),
                outcome.passedTests(),
                outcome.totalTests(),
                outcome.executionTimeMs(),
                outcome.memoryKb(),
                outcome.feedback(),
                lifeLost
        );
        submissionRepository.save(submission);

        eventPublisher.publishChallengeSubmitted(
                submission.getId(),
                ctx.courseId(),
                actor.userId(),
                ctx.challengeId(),
                ctx.category().name(),
                ctx.attemptNumber(),
                outcome.status().name(),
                ctx.difficulty().name(),
                ctx.practiceMode(),
                ctx.subtype(),
                ctx.maxRetries()
        );

        if (outcome.status() == SubmissionStatus.PASSED) {
            if (!ctx.llmGenerated()) {
                xpProjectionUpdater.onChallengeCompleted(ctx.courseId(), actor.userId(), ctx.difficulty());
            }
            eventPublisher.publishChallengeCompleted(
                    submission.getId(),
                    ctx.courseId(),
                    actor.userId(),
                    ctx.challengeId(),
                    ctx.difficulty().name(),
                    ctx.mandatory(),
                    ctx.llmGenerated(),
                    ctx.attemptNumber(),
                    ctx.maxRetries()
            );
        } else if (outcome.status() == SubmissionStatus.FAILED) {
            eventPublisher.publishChallengeFailed(
                    ctx.courseId(),
                    actor.userId(),
                    ctx.challengeId(),
                    ctx.attemptNumber(),
                    ctx.maxRetries(),
                    lifeLost
            );
        }

        return SubmissionView.from(submission);
    }

    private void assertSectionUnlockedIfAssigned(CourseEntity course, UUID challengeId, AuthenticatedUser actor) {
        if (actor.role() == Role.ADMIN
                || (actor.role() == Role.PROFESOR && course.getProfessorId().equals(actor.userId()))) {
            return;
        }
        List<RoadmapSectionEntity> sections = sectionRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAsc(course.getId());
        if (sections.isEmpty()) {
            throw DomainException.forbidden("CHALLENGE_NOT_IN_COURSE_ROADMAP",
                    "El desafio no pertenece al roadmap activo de este curso.");
        }
        List<UUID> sectionIds = sections.stream().map(RoadmapSectionEntity::getId).toList();
        List<RoadmapNodeEntity> nodes = nodeRepository.findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(sectionIds);
        RoadmapNodeEntity match = nodes.stream()
                .filter(n -> challengeId.equals(n.getChallengeId()))
                .findFirst()
                .orElse(null);
        if (match == null) {
            throw DomainException.forbidden("CHALLENGE_NOT_IN_COURSE_ROADMAP",
                    "El desafio no pertenece al roadmap activo de este curso.");
        }
        RoadmapSectionEntity section = sections.stream()
                .filter(s -> s.getId().equals(match.getSectionId()))
                .findFirst()
                .orElse(null);
        if (section == null || section.getOrderIndex() == 0) {
            return;
        }
        int studentXp = xpRepository
                .findById(new StudentCourseXpEntity.StudentCourseXpId(course.getId(), actor.userId()))
                .map(StudentCourseXpEntity::getTotalXp)
                .orElse(0);
        if (studentXp < section.getUnlockXpThreshold()) {
            throw DomainException.forbidden("SECTION_LOCKED",
                    "Seccion bloqueada: requiere " + section.getUnlockXpThreshold() + " XP (actual: " + studentXp + ").");
        }
    }

    private boolean evaluateTheoretical(String subtype, JsonNode config, JsonNode answer) {
        if (config == null || answer == null) {
            return false;
        }
        return switch (subtype) {
            case "MULTIPLE_CHOICE" -> config.has("correctIndex")
                    && answer.has("selectedIndex")
                    && config.get("correctIndex").asInt(-1) == answer.get("selectedIndex").asInt(-2);
            case "TRUE_FALSE" -> config.has("correctAnswer")
                    && answer.has("answer")
                    && config.get("correctAnswer").asBoolean() == answer.get("answer").asBoolean(!config.get("correctAnswer").asBoolean());
            case "MATCHING" -> config.has("correctPairs")
                    && answer.has("pairs")
                    && config.get("correctPairs").equals(answer.get("pairs"));
            case "ORDERING" -> config.has("correctOrder")
                    && answer.has("orderedItems")
                    && config.get("correctOrder").equals(answer.get("orderedItems"));
            case "OPEN_RESPONSE", "CONVERSATION", "DEBATE" ->
                    answer.has("text") && StringUtils.hasText(answer.get("text").asText());
            default -> false;
        };
    }

    public record SubmitCommand(String sourceCode, Integer languageId, JsonNode theoreticalAnswer) {
    }

    record PendingContext(
            UUID submissionId,
            UUID courseId,
            UUID challengeId,
            UUID studentUserId,
            int attemptNumber,
            boolean practiceMode,
            boolean llmGenerated,
            ChallengeCategory category,
            String subtype,
            com.codepath.academic.domain.model.ChallengeDifficulty difficulty,
            boolean mandatory,
            int maxRetries,
            Integer languageId,
            JsonNode theoreticalConfig,
            JsonNode testCases
    ) {
    }

    record EvaluationOutcome(
            SubmissionStatus status,
            int passedTests,
            int totalTests,
            Integer executionTimeMs,
            Integer memoryKb,
            JsonNode feedback
    ) {
    }

    public record SubmissionView(
            UUID id,
            UUID courseId,
            UUID challengeId,
            UUID studentUserId,
            int attemptNumber,
            ChallengeCategory submissionType,
            SubmissionStatus status,
            int passedTests,
            int totalTests,
            Integer executionTimeMs,
            Integer memoryKb,
            JsonNode feedback,
            boolean lifeLost,
            Instant createdAt
    ) {
        public static SubmissionView from(ChallengeSubmissionEntity entity) {
            return new SubmissionView(
                    entity.getId(),
                    entity.getCourseId(),
                    entity.getChallengeId(),
                    entity.getStudentUserId(),
                    entity.getAttemptNumber(),
                    entity.getSubmissionType(),
                    entity.getStatus(),
                    entity.getPassedTests(),
                    entity.getTotalTests(),
                    entity.getExecutionTimeMs(),
                    entity.getMemoryKb(),
                    entity.getFeedbackJson(),
                    entity.isLifeLost(),
                    entity.getCreatedAt()
            );
        }
    }
}
