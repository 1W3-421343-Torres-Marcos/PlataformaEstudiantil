package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.CourseExamEntity;
import com.codepath.academic.domain.model.CourseStatus;
import com.codepath.academic.domain.repository.CourseExamRepository;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.service.SubmissionService.SubmissionView;
import com.codepath.academic.domain.service.SubmissionService.SubmitCommand;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Modo Examen sincrónico con ventana horaria estricta verificada por reloj del servidor (RF-EXA-01).
 */
@Service
public class ExamModeService {

    private final CourseRepository courseRepository;
    private final CourseExamRepository examRepository;
    private final EnrollmentService enrollmentService;
    private final SubmissionService submissionService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ExamModeService(
            CourseRepository courseRepository,
            CourseExamRepository examRepository,
            EnrollmentService enrollmentService,
            SubmissionService submissionService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.courseRepository = courseRepository;
        this.examRepository = examRepository;
        this.enrollmentService = enrollmentService;
        this.submissionService = submissionService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public ExamView create(UUID courseId, CreateExamCommand cmd, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN && actor.role() != Role.PROFESOR) {
            throw DomainException.forbidden("STAFF_ROLE_REQUIRED", "Solo PROFESOR o ADMIN pueden programar examenes.");
        }
        CourseEntity course = courseRepository.findById(courseId)
                .filter(CourseEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (course.getStatus() == CourseStatus.ARCHIVED) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso esta archivado.");
        }
        if (actor.role() == Role.PROFESOR && !course.getProfessorId().equals(actor.userId())) {
            throw DomainException.forbidden("NOT_COURSE_OWNER", "Solo el docente titular puede crear examenes.");
        }
        if (cmd.startsAt() == null || cmd.endsAt() == null || !cmd.endsAt().isAfter(cmd.startsAt())) {
            throw DomainException.badRequest("INVALID_EXAM_WINDOW", "La fecha de cierre debe ser posterior al inicio.");
        }
        ArrayNode ids = objectMapper.createArrayNode();
        if (cmd.challengeIds() != null) {
            cmd.challengeIds().forEach(id -> ids.add(id.toString()));
        }
        CourseExamEntity saved = examRepository.save(CourseExamEntity.create(
                courseId, cmd.title(), cmd.description(), cmd.startsAt(), cmd.endsAt(), ids, actor.userId(), clock.instant()
        ));
        return ExamView.from(saved, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<ExamView> list(UUID courseId, AuthenticatedUser actor) {
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        Instant now = clock.instant();
        return examRepository.findByCourseIdAndActiveTrueOrderByStartsAtAsc(courseId).stream()
                .map(e -> ExamView.from(e, now))
                .toList();
    }

    public SubmissionView submitExamChallenge(
            UUID courseId,
            UUID examId,
            UUID challengeId,
            SubmitCommand command,
            AuthenticatedUser actor
    ) {
        CourseExamEntity exam = examRepository.findByIdAndCourseIdAndActiveTrue(examId, courseId)
                .orElseThrow(() -> DomainException.notFound("EXAM_NOT_FOUND", "Examen no encontrado."));
        Instant now = clock.instant();
        if (now.isBefore(exam.getStartsAt())) {
            throw DomainException.forbidden("EXAM_NOT_STARTED", "El examen todavia no ha iniciado.");
        }
        if (!now.isBefore(exam.getEndsAt())) {
            throw DomainException.forbidden("EXAM_WINDOW_CLOSED", "La ventana horaria del examen ha finalizado.");
        }
        return submissionService.submitForExam(courseId, examId, challengeId, command, actor);
    }

    public record CreateExamCommand(
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            List<UUID> challengeIds
    ) {}

    public record ExamView(
            UUID id,
            UUID courseId,
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            String windowStatus,
            List<UUID> challengeIds,
            Instant serverNow
    ) {
        public static ExamView from(CourseExamEntity e, Instant now) {
            String status = now.isBefore(e.getStartsAt()) ? "UPCOMING"
                    : (now.isBefore(e.getEndsAt()) ? "OPEN" : "CLOSED");
            List<UUID> ids = new ArrayList<>();
            JsonNode arr = e.getChallengeIdsJson();
            if (arr != null && arr.isArray()) {
                arr.forEach(n -> ids.add(UUID.fromString(n.asText())));
            }
            return new ExamView(
                    e.getId(), e.getCourseId(), e.getTitle(), e.getDescription(),
                    e.getStartsAt(), e.getEndsAt(), status, ids, now
            );
        }
    }
}
