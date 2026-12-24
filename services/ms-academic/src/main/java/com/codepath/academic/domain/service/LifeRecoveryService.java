package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.ChallengeEntity;
import com.codepath.academic.domain.model.ChallengeSubmissionEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.model.SubmissionStatus;
import com.codepath.academic.domain.repository.ChallengeRepository;
import com.codepath.academic.domain.repository.ChallengeSubmissionRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import com.codepath.academic.domain.service.ChallengeService.ChallengeView;
import com.codepath.academic.domain.service.SubmissionService.EvaluationOutcome;
import com.codepath.academic.domain.service.SubmissionService.PendingContext;
import com.codepath.academic.domain.service.SubmissionService.SubmissionView;
import com.codepath.academic.domain.service.SubmissionService.SubmitCommand;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pool aleatorio de recuperacion de vidas cuando un alumno llega a 0 vidas (RF-VID-04..09).
 * Reutiliza evaluacion no transaccional de SubmissionService (3 fases HikariCP-safe).
 */
@Service
public class LifeRecoveryService {

    private final CourseRepository courseRepository;
    private final ChallengeRepository challengeRepository;
    private final ChallengeSubmissionRepository submissionRepository;
    private final StudentCourseXpRepository xpRepository;
    private final EnrollmentService enrollmentService;
    private final SubmissionService submissionService;
    private final AcademicEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final TransactionTemplate txTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    public LifeRecoveryService(
            CourseRepository courseRepository,
            ChallengeRepository challengeRepository,
            ChallengeSubmissionRepository submissionRepository,
            StudentCourseXpRepository xpRepository,
            EnrollmentService enrollmentService,
            SubmissionService submissionService,
            AcademicEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.courseRepository = courseRepository;
        this.challengeRepository = challengeRepository;
        this.submissionRepository = submissionRepository;
        this.xpRepository = xpRepository;
        this.enrollmentService = enrollmentService;
        this.submissionService = submissionService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional
    public ChallengeView nextRecoveryChallenge(UUID courseId, AuthenticatedUser actor) {
        requireActiveCourseAndLockedStudent(courseId, actor);
        StudentCourseXpEntity xp = requireLockedStudentXp(courseId, actor);

        if (xp.getActiveRecoveryChallengeId() != null) {
            ChallengeEntity existing = challengeRepository
                    .findByIdAndActiveTrue(xp.getActiveRecoveryChallengeId())
                    .filter(ChallengeEntity::isLifeRecoveryPool)
                    .orElse(null);
            if (existing != null) {
                return ChallengeView.from(existing);
            }
        }

        List<ChallengeEntity> pool = challengeRepository.findByLifeRecoveryPoolTrueAndActiveTrueOrderByCreatedAtAsc();
        if (pool.isEmpty()) {
            throw DomainException.conflict("RECOVERY_POOL_EMPTY",
                    "No hay desafios habilitados en el pool de recuperacion de vidas.");
        }

        Set<UUID> passedIds = Set.copyOf(
                submissionRepository.findPassedChallengeIdsByCourseIdAndStudentUserId(courseId, actor.userId())
        );
        List<ChallengeEntity> prioritized = pool.stream()
                .filter(c -> !passedIds.contains(c.getId()))
                .toList();
        List<ChallengeEntity> candidates = prioritized.isEmpty() ? pool : prioritized;

        ChallengeEntity picked = candidates.get(secureRandom.nextInt(candidates.size()));
        xp.assignActiveRecoveryChallenge(picked.getId(), clock.instant());
        xpRepository.save(xp);
        return ChallengeView.from(picked);
    }

    /**
     * Intencionalmente SIN @Transactional: la ejecucion Judge0 corre fuera de cualquier TX de base de datos.
     */
    public SubmissionView submitRecovery(UUID courseId, SubmitCommand command, AuthenticatedUser actor) {
        PendingContext pending = txTemplate.execute(status ->
                createPendingRecoverySubmission(courseId, command, actor));

        if (pending == null) {
            throw new IllegalStateException("No se pudo iniciar el intento de recuperacion pendiente.");
        }

        EvaluationOutcome outcome = submissionService.evaluateOutsideTransaction(pending, command);

        return txTemplate.execute(status ->
                finalizeRecoverySubmission(pending, outcome, actor));
    }

    private PendingContext createPendingRecoverySubmission(
            UUID courseId,
            SubmitCommand command,
            AuthenticatedUser actor
    ) {
        requireActiveCourseAndLockedStudent(courseId, actor);
        StudentCourseXpEntity xp = requireLockedStudentXp(courseId, actor);

        UUID assignedChallengeId = xp.getActiveRecoveryChallengeId();
        if (assignedChallengeId == null) {
            throw DomainException.conflict("RECOVERY_CHALLENGE_NOT_ASSIGNED",
                    "Debes solicitar primero un desafio del pool de recuperacion (/life-recovery/next).");
        }

        ChallengeEntity challenge = challengeRepository.findByIdAndActiveTrue(assignedChallengeId)
                .filter(ChallengeEntity::isLifeRecoveryPool)
                .orElseThrow(() -> DomainException.conflict("RECOVERY_POOL_CHALLENGE_UNAVAILABLE",
                        "El desafio de recuperacion asignado ya no esta disponible; solicita uno nuevo."));

        Integer effectiveLangId = submissionService.validateAndResolveLanguageId(challenge, command);
        int attemptNumber = (int) submissionRepository.countByCourseIdAndChallengeIdAndStudentUserId(
                courseId, challenge.getId(), actor.userId()) + 1;

        ChallengeSubmissionEntity saved = submissionRepository.save(ChallengeSubmissionEntity.createPending(
                courseId,
                challenge.getId(),
                actor.userId(),
                attemptNumber,
                challenge.getCategory(),
                command.sourceCode(),
                effectiveLangId,
                command.theoreticalAnswer(),
                objectMapper.createObjectNode(),
                clock.instant()
        ));

        return new PendingContext(
                saved.getId(),
                courseId,
                challenge.getId(),
                actor.userId(),
                attemptNumber,
                false,
                false,
                challenge.getCategory(),
                challenge.getSubtype(),
                challenge.getDifficulty(),
                false,
                Integer.MAX_VALUE,
                effectiveLangId,
                challenge.getTheoreticalConfig(),
                challenge.getTestCases()
        );
    }

    private SubmissionView finalizeRecoverySubmission(
            PendingContext ctx,
            EvaluationOutcome outcome,
            AuthenticatedUser actor
    ) {
        ChallengeSubmissionEntity submission = submissionRepository.findById(ctx.submissionId())
                .orElseThrow(() -> new IllegalStateException("Intento de recuperacion pendiente no encontrado."));

        // Pool de recuperacion: reintentos ilimitados sin perdida de vida (lifeLost = false siempre).
        submission.complete(
                outcome.status(),
                outcome.passedTests(),
                outcome.totalTests(),
                outcome.executionTimeMs(),
                outcome.memoryKb(),
                outcome.feedback(),
                false
        );
        submissionRepository.save(submission);

        eventPublisher.publishChallengeSubmitted(
                submission.getId(),
                ctx.courseId(),
                actor.userId(),
                ctx.challengeId(),
                ctx.category().name(),
                ctx.attemptNumber()
        );

        if (outcome.status() == SubmissionStatus.PASSED) {
            xpRepository.findById(new StudentCourseXpEntity.StudentCourseXpId(ctx.courseId(), actor.userId()))
                    .ifPresent(xp -> {
                        xp.clearActiveRecoveryChallenge(clock.instant());
                        xpRepository.save(xp);
                    });
            eventPublisher.publishLifeRecoveryCompleted(
                    ctx.courseId(),
                    actor.userId(),
                    ctx.challengeId(),
                    ctx.attemptNumber()
            );
        }

        return SubmissionView.from(submission);
    }

    private void requireActiveCourseAndLockedStudent(UUID courseId, AuthenticatedUser actor) {
        if (actor.role() != Role.ALUMNO) {
            throw DomainException.forbidden("LIFE_RECOVERY_STUDENT_ONLY",
                    "Solo los alumnos pueden utilizar el pool de recuperacion de vidas.");
        }
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (course.getStatus() == CourseStatus.ARCHIVED) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY",
                    "El curso esta archivado y no admite recuperacion de vidas.");
        }
        if (course.getStatus() != CourseStatus.ACTIVE) {
            throw DomainException.conflict("COURSE_NOT_ACTIVE", "El curso no esta activo.");
        }
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
    }

    private StudentCourseXpEntity requireLockedStudentXp(UUID courseId, AuthenticatedUser actor) {
        StudentCourseXpEntity xp = xpRepository
                .findById(new StudentCourseXpEntity.StudentCourseXpId(courseId, actor.userId()))
                .orElse(null);
        if (xp == null || !xp.isZeroLivesLocked()) {
            throw DomainException.conflict("RECOVERY_NOT_REQUIRED",
                    "Aun tienes vidas disponibles; no necesitas recuperacion.");
        }
        return xp;
    }
}
