package com.codepath.engagement.domain.service;

import com.codepath.engagement.domain.model.CourseEngagementProjectionEntity;
import com.codepath.engagement.domain.model.CourseEnrollmentProjectionEntity;
import com.codepath.engagement.domain.model.SurveyCompletionEntity;
import com.codepath.engagement.domain.model.SurveyCompletionStatus;
import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.model.SurveyPeriodEntity;
import com.codepath.engagement.domain.model.UserEngagementProjectionEntity;
import com.codepath.engagement.domain.port.SurveyCommentModerationPort;
import com.codepath.engagement.domain.repository.CourseEngagementProjectionRepository;
import com.codepath.engagement.domain.repository.CourseEnrollmentProjectionRepository;
import com.codepath.engagement.domain.repository.SurveyCompletionRepository;
import com.codepath.engagement.domain.repository.SurveyPeriodRepository;
import com.codepath.engagement.domain.repository.UserEngagementProjectionRepository;
import com.codepath.engagement.messaging.EngagementEventPublisher;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Gestion de encuestas CSAT 5* (3 dimensiones) con anonimato estructural y gate academico (RF-ENC-01..13).
 */
@Service
public class SurveyService {

    private final SurveyPeriodRepository surveyPeriodRepository;
    private final SurveyCompletionRepository surveyCompletionRepository;
    private final CourseEngagementProjectionRepository courseRepository;
    private final CourseEnrollmentProjectionRepository enrollmentRepository;
    private final UserEngagementProjectionRepository userRepository;
    private final SurveyCommentModerationPort moderationPort;
    private final EngagementEventPublisher eventPublisher;
    private final Clock clock;

    public SurveyService(
            SurveyPeriodRepository surveyPeriodRepository,
            SurveyCompletionRepository surveyCompletionRepository,
            CourseEngagementProjectionRepository courseRepository,
            CourseEnrollmentProjectionRepository enrollmentRepository,
            UserEngagementProjectionRepository userRepository,
            SurveyCommentModerationPort moderationPort,
            EngagementEventPublisher eventPublisher,
            Clock clock
    ) {
        this.surveyPeriodRepository = surveyPeriodRepository;
        this.surveyCompletionRepository = surveyCompletionRepository;
        this.courseRepository = courseRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.userRepository = userRepository;
        this.moderationPort = moderationPort;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<PendingSurveyView> listPendingSurveys(AuthenticatedUser actor) {
        Instant now = clock.instant();
        Set<UUID> completedPeriodIds = surveyCompletionRepository.findByUserId(actor.userId()).stream()
                .map(SurveyCompletionEntity::getSurveyPeriodId)
                .collect(Collectors.toSet());

        List<PendingSurveyView> pending = new ArrayList<>();

        List<String> enrolledCourseIds = enrollmentRepository.findByIdStudentUserId(actor.userId()).stream()
                .map(e -> e.getCourseId().toString())
                .toList();
        if (!enrolledCourseIds.isEmpty()) {
            for (SurveyPeriodEntity p : surveyPeriodRepository.findBySurveyKindAndTargetScopeIdInAndActiveTrue(
                    SurveyKind.COURSE_CLOSING, enrolledCourseIds)) {
                if (!completedPeriodIds.contains(p.getId())) {
                    pending.add(PendingSurveyView.from(p));
                }
            }
        }

        UserEngagementProjectionEntity userProj = userRepository.findById(actor.userId()).orElse(null);
        if (userProj != null && userProj.getRegisteredAt() != null
                && !userProj.getRegisteredAt().isAfter(now.minus(30, ChronoUnit.DAYS))) {
            surveyPeriodRepository.findBySurveyKindAndTargetScopeId(SurveyKind.PLATFORM_30D, "PLATFORM_30D")
                    .filter(SurveyPeriodEntity::isActive)
                    .filter(p -> !completedPeriodIds.contains(p.getId()))
                    .ifPresent(p -> pending.add(PendingSurveyView.from(p)));
        }

        for (SurveyPeriodEntity p : surveyPeriodRepository.findBySurveyKindAndActiveTrue(SurveyKind.PLATFORM_PERIOD)) {
            boolean open = !p.getOpensAt().isAfter(now) && (p.getClosesAt() == null || !p.getClosesAt().isBefore(now));
            if (open && !completedPeriodIds.contains(p.getId())) {
                pending.add(PendingSurveyView.from(p));
            }
        }

        return pending;
    }

    @Transactional(readOnly = true)
    public CourseSurveyStatusView getCourseSurveyStatus(UUID courseId, AuthenticatedUser actor) {
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId).orElse(null);
        SurveyPeriodEntity period = surveyPeriodRepository
                .findBySurveyKindAndTargetScopeId(SurveyKind.COURSE_CLOSING, courseId.toString())
                .orElse(null);

        boolean closed = course != null && (course.isGradesConfirmed() || "ARCHIVED".equalsIgnoreCase(course.getCourseStatus()));
        boolean surveyRequired = (period != null && period.isActive()) || closed;
        if (period == null) {
            return new CourseSurveyStatusView(courseId, null, surveyRequired, false, null);
        }

        SurveyCompletionEntity completion = surveyCompletionRepository
                .findBySurveyPeriodIdAndUserId(period.getId(), actor.userId())
                .orElse(null);
        return new CourseSurveyStatusView(
                courseId,
                period.getId(),
                surveyRequired,
                completion != null,
                completion != null ? completion.getStatus().name() : null
        );
    }

    @Transactional
    public SurveyCompletionView submitSurvey(UUID surveyPeriodId, SubmitSurveyCommand command, AuthenticatedUser actor) {
        if (command == null) {
            throw DomainException.badRequest("INVALID_CSAT_PAYLOAD", "Debe enviar las calificaciones CSAT de 1 a 5.");
        }
        validateScore(command.dim1Score(), "dim1Score");
        validateScore(command.dim2Score(), "dim2Score");
        validateScore(command.dim3Score(), "dim3Score");

        SurveyPeriodEntity period = requireActiveEligiblePeriod(surveyPeriodId, actor);
        if (surveyCompletionRepository.existsBySurveyPeriodIdAndUserId(surveyPeriodId, actor.userId())) {
            throw DomainException.conflict("SURVEY_ALREADY_ANSWERED", "Ya registraste una respuesta para esta encuesta.");
        }

        boolean extreme = isExtreme(command.dim1Score())
                || isExtreme(command.dim2Score())
                || isExtreme(command.dim3Score());
        String cleanComment = command.commentText() != null ? command.commentText().trim() : null;
        if (extreme && !StringUtils.hasText(cleanComment)) {
            throw DomainException.badRequest("EXTREME_SCORE_COMMENT_REQUIRED",
                    "Las calificaciones de 1 o 5 estrellas requieren un comentario obligatorio.");
        }
        if (extreme) {
            moderationPort.validateExtremeComment(period.getSurveyKind().name(), cleanComment);
        }

        Instant now = clock.instant();
        SurveyCompletionEntity saved = surveyCompletionRepository.save(SurveyCompletionEntity.create(
                surveyPeriodId, actor.userId(), SurveyCompletionStatus.COMPLETED, now
        ));

        UUID courseId = resolveCourseIdIfClosing(period);
        String batchWindow = now.atZone(ZoneOffset.UTC).toLocalDate().toString();

        eventPublisher.publishSurveyCompleted(
                period.getId(),
                period.getSurveyKind().name(),
                period.getTargetScopeId(),
                courseId,
                actor.userId()
        );
        eventPublisher.publishAnonymousSurveyIngest(
                period.getSurveyKind().name(),
                period.getTargetScopeId(),
                batchWindow,
                command.dim1Score(),
                command.dim2Score(),
                command.dim3Score(),
                StringUtils.hasText(cleanComment) ? cleanComment : null
        );

        return new SurveyCompletionView(
                saved.getSurveyPeriodId(),
                period.getSurveyKind().name(),
                saved.getStatus().name(),
                true,
                saved.getRecordedAt()
        );
    }

    @Transactional
    public SurveyCompletionView declineSurvey(UUID surveyPeriodId, AuthenticatedUser actor) {
        SurveyPeriodEntity period = requireActiveEligiblePeriod(surveyPeriodId, actor);
        if (surveyCompletionRepository.existsBySurveyPeriodIdAndUserId(surveyPeriodId, actor.userId())) {
            throw DomainException.conflict("SURVEY_ALREADY_ANSWERED", "Ya registraste una respuesta para esta encuesta.");
        }

        Instant now = clock.instant();
        SurveyCompletionEntity saved = surveyCompletionRepository.save(SurveyCompletionEntity.create(
                surveyPeriodId, actor.userId(), SurveyCompletionStatus.DECLINED, now
        ));

        UUID courseId = resolveCourseIdIfClosing(period);
        eventPublisher.publishSurveyCompleted(
                period.getId(),
                period.getSurveyKind().name(),
                period.getTargetScopeId(),
                courseId,
                actor.userId()
        );

        return new SurveyCompletionView(
                saved.getSurveyPeriodId(),
                period.getSurveyKind().name(),
                saved.getStatus().name(),
                true,
                saved.getRecordedAt()
        );
    }

    @Transactional
    public PendingSurveyView createPlatformPeriod(CreateSurveyPeriodCommand command, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Solo ADMIN puede abrir periodos de encuesta de plataforma.");
        }
        if (command == null || !StringUtils.hasText(command.targetScopeId()) || !StringUtils.hasText(command.title())) {
            throw DomainException.badRequest("INVALID_SURVEY_PERIOD", "targetScopeId y title son obligatorios.");
        }
        String scope = command.targetScopeId().trim();
        if (surveyPeriodRepository.findBySurveyKindAndTargetScopeId(SurveyKind.PLATFORM_PERIOD, scope).isPresent()) {
            throw DomainException.conflict("SURVEY_PERIOD_EXISTS", "Ya existe un periodo con ese identificador.");
        }

        Instant now = clock.instant();
        SurveyPeriodEntity saved = surveyPeriodRepository.save(SurveyPeriodEntity.create(
                SurveyKind.PLATFORM_PERIOD,
                scope,
                command.title().trim(),
                command.opensAt() != null ? command.opensAt() : now,
                command.closesAt(),
                now
        ));
        return PendingSurveyView.from(saved);
    }

    private SurveyPeriodEntity requireActiveEligiblePeriod(UUID surveyPeriodId, AuthenticatedUser actor) {
        SurveyPeriodEntity period = surveyPeriodRepository.findById(surveyPeriodId)
                .orElseThrow(() -> DomainException.notFound("SURVEY_PERIOD_NOT_FOUND", "Periodo de encuesta no encontrado."));
        Instant now = clock.instant();
        if (!period.isActive() || (period.getClosesAt() != null && period.getClosesAt().isBefore(now))) {
            throw DomainException.conflict("SURVEY_PERIOD_CLOSED", "El periodo de encuesta se encuentra cerrado.");
        }
        if (period.getSurveyKind() == SurveyKind.COURSE_CLOSING) {
            UUID courseId = UUID.fromString(period.getTargetScopeId());
            if (!enrollmentRepository.existsById(new CourseEnrollmentProjectionEntity.CourseEnrollmentId(courseId, actor.userId()))) {
                throw DomainException.forbidden("SURVEY_ENROLLMENT_REQUIRED",
                        "Solo alumnos inscriptos en el curso pueden responder su encuesta de cierre.");
            }
        }
        return period;
    }

    private UUID resolveCourseIdIfClosing(SurveyPeriodEntity period) {
        if (period.getSurveyKind() == SurveyKind.COURSE_CLOSING) {
            return UUID.fromString(period.getTargetScopeId());
        }
        return null;
    }

    private void validateScore(Integer score, String field) {
        if (score == null || score < 1 || score > 5) {
            throw DomainException.badRequest("INVALID_CSAT_SCORE",
                    "La dimension " + field + " debe ser un entero entre 1 y 5 estrellas (sin NPS).");
        }
    }

    private boolean isExtreme(int score) {
        return score == 1 || score == 5;
    }

    public record SubmitSurveyCommand(Integer dim1Score, Integer dim2Score, Integer dim3Score, String commentText) {
    }

    public record CreateSurveyPeriodCommand(String targetScopeId, String title, Instant opensAt, Instant closesAt) {
    }

    public record PendingSurveyView(
            UUID surveyPeriodId,
            String surveyKind,
            String targetScopeId,
            String title,
            Instant opensAt,
            Instant closesAt
    ) {
        public static PendingSurveyView from(SurveyPeriodEntity entity) {
            return new PendingSurveyView(
                    entity.getId(),
                    entity.getSurveyKind().name(),
                    entity.getTargetScopeId(),
                    entity.getTitle(),
                    entity.getOpensAt(),
                    entity.getClosesAt()
            );
        }
    }

    public record CourseSurveyStatusView(
            UUID courseId,
            UUID surveyPeriodId,
            boolean surveyRequired,
            boolean gateSatisfied,
            String completionStatus
    ) {
    }

    public record SurveyCompletionView(
            UUID surveyPeriodId,
            String surveyKind,
            String status,
            boolean gateSatisfied,
            Instant recordedAt
    ) {
    }
}
