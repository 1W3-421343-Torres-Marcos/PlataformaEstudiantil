package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEnrollmentEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.model.GuidedTourStatus;
import com.codepath.academic.domain.model.UserGuidedTourProgressEntity;
import com.codepath.academic.domain.repository.CourseEnrollmentRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.UserGuidedTourProgressRepository;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Guided Tour obligatorio general y por rol (Git precargado / carga de desafio / gobernanza),
 * recompensa real aislada en curso y tour especial de canje (RF-TUR-01..04).
 */
@Service
public class GuidedTourService {

    public static final int DEFAULT_REWARD_XP = 50;
    public static final int DEFAULT_REWARD_COINS = 300;
    public static final String DEFAULT_REWARD_BADGE = "ONBOARDING_PIONEER";

    private static final List<String> STUDENT_REQUIRED_STEPS =
            List.of("GIT_STATUS", "GIT_BRANCH", "GIT_COMMIT", "GIT_PUSH");
    private static final List<String> PROFESSOR_REQUIRED_STEPS = List.of("CHALLENGE_DRAFT");
    private static final List<String> ADMIN_REQUIRED_STEPS = List.of("ADMIN_GOVERNANCE_ACK");
    private static final Set<String> VALID_DIFFICULTIES = Set.of("BASICO", "MEDIO", "AVANZADO");

    private final UserGuidedTourProgressRepository progressRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final CourseRepository courseRepository;
    private final ParameterCacheReader parameterCacheReader;
    private final AcademicEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final boolean enforceTour;

    public GuidedTourService(
            UserGuidedTourProgressRepository progressRepository,
            CourseEnrollmentRepository enrollmentRepository,
            CourseRepository courseRepository,
            ParameterCacheReader parameterCacheReader,
            AcademicEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${app.guided-tour.enforce:true}") boolean enforceTour
    ) {
        this.progressRepository = progressRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.courseRepository = courseRepository;
        this.parameterCacheReader = parameterCacheReader;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.enforceTour = enforceTour;
    }

    @Transactional
    public GuidedTourStatusView getStatus(AuthenticatedUser actor) {
        UserGuidedTourProgressEntity progress = findOrCreate(actor);
        return GuidedTourStatusView.from(progress, requiredStepsFor(actor.role()), readCompletedSteps(progress));
    }

    @Transactional
    public GuidedTourStatusView completeGeneralTour(AuthenticatedUser actor) {
        UserGuidedTourProgressEntity progress = findOrCreate(actor);
        progress.markGeneralCompleted(clock.instant());
        progressRepository.save(progress);
        return GuidedTourStatusView.from(progress, requiredStepsFor(actor.role()), readCompletedSteps(progress));
    }

    @Transactional
    public RoleStepValidationResult validateRoleStep(String rawStepKey, Map<String, Object> input, AuthenticatedUser actor) {
        if (!StringUtils.hasText(rawStepKey)) {
            throw DomainException.badRequest("INVALID_TOUR_STEP", "stepKey es obligatorio.");
        }
        String stepKey = rawStepKey.trim().toUpperCase();
        UserGuidedTourProgressEntity progress = findOrCreate(actor);
        Map<String, Object> safeInput = input != null ? input : Map.of();

        boolean valid;
        String feedbackCode;
        switch (actor.role()) {
            case ALUMNO -> {
                String cmd = readText(safeInput, "command").trim().replaceAll("\\s+", " ").toLowerCase();
                valid = switch (stepKey) {
                    case "GIT_STATUS" -> cmd.equals("git status");
                    case "GIT_BRANCH" -> cmd.matches("^git (checkout -b|switch -c) [a-z0-9._/-]+$");
                    case "GIT_COMMIT" -> cmd.contains("git add") && cmd.matches(".*git commit -m ['\"].+['\"].*");
                    case "GIT_PUSH" -> cmd.matches("^git push( -u)? origin [a-z0-9._/-]+$");
                    default -> throw DomainException.badRequest("INVALID_TOUR_STEP", "Paso no valido para ALUMNO.");
                };
                feedbackCode = valid ? "STEP_VALIDATED" : "INVALID_GIT_COMMAND";
            }
            case PROFESOR -> {
                if (!"CHALLENGE_DRAFT".equals(stepKey)) {
                    throw DomainException.badRequest("INVALID_TOUR_STEP", "Paso no valido para PROFESOR.");
                }
                String title = readText(safeInput, "title").trim();
                String difficulty = readText(safeInput, "difficulty").trim().toUpperCase();
                int maxRetries = readInt(safeInput.get("maxRetries"), -1);
                int par13 = parameterCacheReader.getPar13MaxRetries();
                boolean hasMandatory = safeInput.containsKey("mandatory");
                valid = StringUtils.hasText(title)
                        && VALID_DIFFICULTIES.contains(difficulty)
                        && hasMandatory
                        && maxRetries >= 0
                        && maxRetries <= par13;
                feedbackCode = valid ? "STEP_VALIDATED" : "INVALID_CHALLENGE_DRAFT";
            }
            case ADMIN -> {
                if (!"ADMIN_GOVERNANCE_ACK".equals(stepKey)) {
                    throw DomainException.badRequest("INVALID_TOUR_STEP", "Paso no valido para ADMIN.");
                }
                valid = Boolean.TRUE.equals(safeInput.get("acknowledged"));
                feedbackCode = valid ? "STEP_VALIDATED" : "GOVERNANCE_ACK_REQUIRED";
            }
            default -> throw DomainException.badRequest("INVALID_TOUR_STEP", "Rol no soportado.");
        }

        if (valid) {
            recordCompletedStep(progress, stepKey, clock.instant());
            progressRepository.save(progress);
        }

        return new RoleStepValidationResult(
                stepKey,
                valid,
                feedbackCode,
                GuidedTourStatusView.from(progress, requiredStepsFor(actor.role()), readCompletedSteps(progress))
        );
    }

    @Transactional
    public GuidedTourStatusView completeRoleTour(AuthenticatedUser actor) {
        UserGuidedTourProgressEntity progress = findOrCreate(actor);
        if (progress.getGeneralCompletedAt() == null) {
            throw DomainException.conflict("GUIDED_TOUR_PREREQUISITE_MISSING",
                    "Debes completar primero el recorrido general.");
        }
        List<String> required = requiredStepsFor(actor.role());
        Set<String> completed = readCompletedSteps(progress);
        if (!completed.containsAll(required)) {
            throw DomainException.conflict("GUIDED_TOUR_PREREQUISITE_MISSING",
                    "Faltan pasos obligatorios del recorrido por rol.");
        }

        Instant now = clock.instant();
        if (actor.role() == Role.PROFESOR || actor.role() == Role.ADMIN) {
            progress.markRoleCompletedWithoutReward(now);
            progressRepository.save(progress);
            return GuidedTourStatusView.from(progress, required, completed);
        }

        if (progress.getStatus() == GuidedTourStatus.COMPLETED
                || progress.getStatus() == GuidedTourStatus.AWAITING_REDEMPTION_TOUR) {
            return GuidedTourStatusView.from(progress, required, completed);
        }

        UUID activeCourseId = findFirstActiveEnrolledCourseId(actor.userId());
        if (activeCourseId != null) {
            grantOnboardingReward(progress, activeCourseId, actor.userId(), now);
        } else {
            progress.markRoleCompletedAwaitingCourse(now);
            progressRepository.save(progress);
        }
        return GuidedTourStatusView.from(progress, required, completed);
    }

    /**
     * Otorga la recompensa diferida cuando un alumno que ya completo el tour de rol
     * obtiene su primera matricula activa validada o por excepcion.
     */
    @Transactional
    public void triggerDeferredRewardIfEligible(UUID studentUserId, UUID courseId) {
        UserGuidedTourProgressEntity progress = progressRepository.findById(studentUserId).orElse(null);
        if (progress == null
                || progress.getStatus() != GuidedTourStatus.ROLE_DONE_AWAITING_REWARD_COURSE
                || progress.getRewardEventId() != null) {
            return;
        }
        CourseEntity course = courseRepository.findById(courseId).orElse(null);
        if (course == null || !course.isActive() || course.getStatus() != CourseStatus.ACTIVE) {
            return;
        }
        grantOnboardingReward(progress, courseId, studentUserId, clock.instant());
    }

    @Transactional
    public GuidedTourStatusView completeRedemptionTour(AuthenticatedUser actor) {
        UserGuidedTourProgressEntity progress = findOrCreate(actor);
        if (progress.getStatus() == GuidedTourStatus.COMPLETED) {
            return GuidedTourStatusView.from(progress, requiredStepsFor(actor.role()), readCompletedSteps(progress));
        }
        if (progress.getStatus() != GuidedTourStatus.AWAITING_REDEMPTION_TOUR) {
            throw DomainException.conflict("GUIDED_TOUR_PREREQUISITE_MISSING",
                    "Debes completar el tour de rol y recibir la recompensa en un curso activo antes del tour de canje.");
        }
        progress.markRedemptionTourCompleted(clock.instant());
        progressRepository.save(progress);
        return GuidedTourStatusView.from(progress, requiredStepsFor(actor.role()), readCompletedSteps(progress));
    }

    @Transactional(readOnly = true)
    public void assertTourCompletedForOperation(AuthenticatedUser actor) {
        if (!enforceTour || actor == null) {
            return;
        }
        UserGuidedTourProgressEntity progress = progressRepository.findById(actor.userId()).orElse(null);
        if (progress == null || progress.getStatus() != GuidedTourStatus.COMPLETED) {
            throw DomainException.forbidden("GUIDED_TOUR_REQUIRED",
                    "Debes completar el Guided Tour obligatorio antes de operar en la plataforma.");
        }
    }

    private void grantOnboardingReward(
            UserGuidedTourProgressEntity progress,
            UUID courseId,
            UUID studentUserId,
            Instant now
    ) {
        UUID rewardEventId = UUID.randomUUID();
        progress.markRewardGranted(courseId, rewardEventId, now);
        progressRepository.save(progress);
        eventPublisher.publishGuidedTourCompleted(
                rewardEventId,
                courseId,
                studentUserId,
                DEFAULT_REWARD_XP,
                DEFAULT_REWARD_COINS,
                DEFAULT_REWARD_BADGE
        );
    }

    private UUID findFirstActiveEnrolledCourseId(UUID studentUserId) {
        List<CourseEnrollmentEntity> enrollments = enrollmentRepository
                .findByStudentUserIdOrderByCreatedAtDesc(studentUserId);
        for (CourseEnrollmentEntity e : enrollments) {
            if (!e.hasCourseAccess()) {
                continue;
            }
            CourseEntity course = courseRepository.findById(e.getCourseId()).orElse(null);
            if (course != null && course.isActive() && course.getStatus() == CourseStatus.ACTIVE) {
                return course.getId();
            }
        }
        return null;
    }

    private UserGuidedTourProgressEntity findOrCreate(AuthenticatedUser actor) {
        return progressRepository.findById(actor.userId()).orElseGet(() -> {
            ObjectNode payload = objectMapper.createObjectNode();
            payload.putArray("completedSteps");
            if (actor.role() == Role.ALUMNO) {
                ObjectNode repo = payload.putObject("gitRepo");
                repo.put("name", "codepath-onboarding-sandbox");
                repo.put("defaultBranch", "main");
                repo.put("modifiedFile", "README.md");
                repo.put("remote", "origin");
            }
            return progressRepository.save(UserGuidedTourProgressEntity.create(
                    actor.userId(), actor.role().name(), payload, clock.instant()));
        });
    }

    private List<String> requiredStepsFor(Role role) {
        return switch (role) {
            case ALUMNO -> STUDENT_REQUIRED_STEPS;
            case PROFESOR -> PROFESSOR_REQUIRED_STEPS;
            case ADMIN -> ADMIN_REQUIRED_STEPS;
        };
    }

    private Set<String> readCompletedSteps(UserGuidedTourProgressEntity progress) {
        Set<String> result = new LinkedHashSet<>();
        JsonNode node = progress.getRoleExercisePayloadJson();
        if (node != null && node.has("completedSteps") && node.get("completedSteps").isArray()) {
            for (JsonNode item : node.get("completedSteps")) {
                if (item.isTextual()) {
                    result.add(item.asText());
                }
            }
        }
        return result;
    }

    private void recordCompletedStep(UserGuidedTourProgressEntity progress, String stepKey, Instant now) {
        ObjectNode root = progress.getRoleExercisePayloadJson() instanceof ObjectNode obj
                ? obj.deepCopy()
                : objectMapper.createObjectNode();
        Set<String> steps = readCompletedSteps(progress);
        steps.add(stepKey);
        ArrayNode arr = objectMapper.createArrayNode();
        steps.forEach(arr::add);
        root.set("completedSteps", arr);
        progress.updateRoleExercisePayload(root, now);
    }

    private String readText(Map<String, Object> input, String key) {
        Object val = input.get(key);
        return val != null ? String.valueOf(val) : "";
    }

    private int readInt(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val != null) {
            try {
                return Integer.parseInt(String.valueOf(val).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public record GuidedTourStatusView(
            UUID userId,
            String userRole,
            GuidedTourStatus status,
            boolean generalCompleted,
            boolean roleTourCompleted,
            List<String> requiredSteps,
            List<String> completedSteps,
            UUID rewardCourseId,
            boolean rewardGranted,
            boolean redemptionTourCompleted,
            boolean canOperate,
            boolean requiresRedemptionTour,
            JsonNode roleExercisePayload
    ) {
        public static GuidedTourStatusView from(
                UserGuidedTourProgressEntity p,
                List<String> requiredSteps,
                Set<String> completedSteps
        ) {
            boolean done = p.getStatus() == GuidedTourStatus.COMPLETED;
            return new GuidedTourStatusView(
                    p.getUserId(),
                    p.getUserRole(),
                    p.getStatus(),
                    p.getGeneralCompletedAt() != null,
                    p.getRoleTourCompletedAt() != null,
                    requiredSteps,
                    List.copyOf(completedSteps),
                    p.getRewardCourseId(),
                    p.getRewardEventId() != null,
                    p.getRedemptionTourCompletedAt() != null,
                    done,
                    p.getStatus() == GuidedTourStatus.AWAITING_REDEMPTION_TOUR,
                    p.getRoleExercisePayloadJson()
            );
        }
    }

    public record RoleStepValidationResult(
            String stepKey,
            boolean valid,
            String feedbackCode,
            GuidedTourStatusView progress
    ) {
    }
}
