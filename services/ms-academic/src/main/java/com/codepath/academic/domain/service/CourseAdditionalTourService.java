package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.CourseAdditionalTourCompletionEntity;
import com.codepath.academic.domain.model.CourseAdditionalTourEntity;
import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.repository.CourseAdditionalTourCompletionRepository;
import com.codepath.academic.domain.repository.CourseAdditionalTourRepository;
import com.codepath.academic.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Tours adicionales opcionales por curso en formato texto, video o presentacion (RF-TUR-05).
 */
@Service
public class CourseAdditionalTourService {

    private static final Set<String> ALLOWED_FORMATS = Set.of("TEXT", "VIDEO", "PRESENTATION");

    private final CourseAdditionalTourRepository tourRepository;
    private final CourseAdditionalTourCompletionRepository completionRepository;
    private final RosterService rosterService;
    private final EnrollmentService enrollmentService;
    private final Clock clock;

    public CourseAdditionalTourService(
            CourseAdditionalTourRepository tourRepository,
            CourseAdditionalTourCompletionRepository completionRepository,
            RosterService rosterService,
            EnrollmentService enrollmentService,
            Clock clock
    ) {
        this.tourRepository = tourRepository;
        this.completionRepository = completionRepository;
        this.rosterService = rosterService;
        this.enrollmentService = enrollmentService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CourseAdditionalTourView> listByCourse(UUID courseId, AuthenticatedUser actor) {
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        List<CourseAdditionalTourEntity> tours =
                tourRepository.findByCourseIdAndActiveTrueOrderByOrderIndexAscCreatedAtAsc(courseId);
        if (tours.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = tours.stream().map(CourseAdditionalTourEntity::getId).toList();
        Set<UUID> completedIds = completionRepository.findByIdUserIdAndIdTourIdIn(actor.userId(), ids).stream()
                .map(c -> c.getId().getTourId())
                .collect(Collectors.toSet());
        return tours.stream()
                .map(t -> CourseAdditionalTourView.from(t, completedIds.contains(t.getId())))
                .toList();
    }

    @Transactional
    public CourseAdditionalTourView create(UUID courseId, UpsertTourCommand cmd, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);
        ValidatedFields fields = validate(cmd);
        CourseAdditionalTourEntity saved = tourRepository.save(CourseAdditionalTourEntity.create(
                courseId,
                fields.title(),
                fields.description(),
                fields.format(),
                fields.contentBody(),
                fields.mediaUrl(),
                Math.max(0, cmd.orderIndex()),
                actor.userId(),
                clock.instant()
        ));
        return CourseAdditionalTourView.from(saved, false);
    }

    @Transactional
    public CourseAdditionalTourView update(UUID courseId, UUID tourId, UpsertTourCommand cmd, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);
        CourseAdditionalTourEntity tour = tourRepository.findByIdAndCourseIdAndActiveTrue(tourId, courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_TOUR_NOT_FOUND", "Tour adicional no encontrado."));
        ValidatedFields fields = validate(cmd);
        tour.update(
                fields.title(),
                fields.description(),
                fields.format(),
                fields.contentBody(),
                fields.mediaUrl(),
                Math.max(0, cmd.orderIndex()),
                clock.instant()
        );
        tourRepository.save(tour);
        boolean completed = completionRepository.existsById(
                new CourseAdditionalTourCompletionEntity.CompletionId(tourId, actor.userId()));
        return CourseAdditionalTourView.from(tour, completed);
    }

    @Transactional
    public void softDelete(UUID courseId, UUID tourId, AuthenticatedUser actor) {
        CourseEntity course = rosterService.findCourseAndAuthorizeManager(courseId, actor);
        rosterService.ensureNotArchived(course);
        CourseAdditionalTourEntity tour = tourRepository.findByIdAndCourseIdAndActiveTrue(tourId, courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_TOUR_NOT_FOUND", "Tour adicional no encontrado."));
        tour.softDelete(clock.instant());
        tourRepository.save(tour);
    }

    @Transactional
    public CourseAdditionalTourView markCompleted(UUID courseId, UUID tourId, AuthenticatedUser actor) {
        enrollmentService.assertStudentHasCourseAccess(courseId, actor);
        CourseAdditionalTourEntity tour = tourRepository.findByIdAndCourseIdAndActiveTrue(tourId, courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_TOUR_NOT_FOUND", "Tour adicional no encontrado."));
        var id = new CourseAdditionalTourCompletionEntity.CompletionId(tourId, actor.userId());
        if (!completionRepository.existsById(id)) {
            completionRepository.save(CourseAdditionalTourCompletionEntity.create(tourId, actor.userId(), clock.instant()));
        }
        return CourseAdditionalTourView.from(tour, true);
    }

    private ValidatedFields validate(UpsertTourCommand cmd) {
        if (cmd == null || !StringUtils.hasText(cmd.title()) || !StringUtils.hasText(cmd.format())) {
            throw DomainException.badRequest("INVALID_COURSE_TOUR", "title y format son obligatorios.");
        }
        String format = cmd.format().trim().toUpperCase();
        if (!ALLOWED_FORMATS.contains(format)) {
            throw DomainException.badRequest("INVALID_COURSE_TOUR_FORMAT", "Formato invalido. Use TEXT, VIDEO o PRESENTATION.");
        }
        String contentBody = cmd.contentBody() != null ? cmd.contentBody().trim() : null;
        String mediaUrl = cmd.mediaUrl() != null ? cmd.mediaUrl().trim() : null;
        if ("TEXT".equals(format) && !StringUtils.hasText(contentBody)) {
            throw DomainException.badRequest("TOUR_TEXT_REQUIRED", "El contenido de texto es obligatorio para formato TEXT.");
        }
        if (("VIDEO".equals(format) || "PRESENTATION".equals(format))) {
            if (!StringUtils.hasText(mediaUrl) || !(mediaUrl.startsWith("https://") || mediaUrl.startsWith("/"))) {
                throw DomainException.badRequest("INVALID_TOUR_MEDIA_URL",
                        "La URL multimedia debe comenzar con https:// o ruta relativa segura /.");
            }
        }
        return new ValidatedFields(
                cmd.title().trim(),
                cmd.description() != null ? cmd.description().trim() : "",
                format,
                StringUtils.hasText(contentBody) ? contentBody : null,
                StringUtils.hasText(mediaUrl) ? mediaUrl : null
        );
    }

    private record ValidatedFields(String title, String description, String format, String contentBody, String mediaUrl) {
    }

    public record UpsertTourCommand(
            String title,
            String description,
            String format,
            String contentBody,
            String mediaUrl,
            int orderIndex
    ) {
    }

    public record CourseAdditionalTourView(
            UUID id,
            UUID courseId,
            String title,
            String description,
            String format,
            String contentBody,
            String mediaUrl,
            int orderIndex,
            boolean completed,
            Instant updatedAt
    ) {
        public static CourseAdditionalTourView from(CourseAdditionalTourEntity e, boolean completed) {
            return new CourseAdditionalTourView(
                    e.getId(),
                    e.getCourseId(),
                    e.getTitle(),
                    e.getDescription(),
                    e.getFormat(),
                    e.getContentBody(),
                    e.getMediaUrl(),
                    e.getOrderIndex(),
                    completed,
                    e.getUpdatedAt()
            );
        }
    }
}
