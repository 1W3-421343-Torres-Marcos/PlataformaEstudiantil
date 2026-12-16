package com.codepath.engagement.domain.service;

import com.codepath.engagement.domain.model.CourseEngagementProjectionEntity;
import com.codepath.engagement.domain.model.CourseEnrollmentProjectionEntity;
import com.codepath.engagement.domain.model.ProcessedEventEntity;
import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.model.SurveyPeriodEntity;
import com.codepath.engagement.domain.model.UserEngagementProjectionEntity;
import com.codepath.engagement.domain.repository.CourseEngagementProjectionRepository;
import com.codepath.engagement.domain.repository.CourseEnrollmentProjectionRepository;
import com.codepath.engagement.domain.repository.ProcessedEventRepository;
import com.codepath.engagement.domain.repository.SurveyPeriodRepository;
import com.codepath.engagement.domain.repository.UserEngagementProjectionRepository;
import com.codepath.engagement.messaging.EventEnvelope;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Mantiene proyecciones locales idempotentes en db_engagement a partir de eventos RabbitMQ.
 */
@Service
public class EngagementProjectionService {

    private static final Logger log = LoggerFactory.getLogger(EngagementProjectionService.class);

    private final ProcessedEventRepository processedEventRepository;
    private final UserEngagementProjectionRepository userRepository;
    private final CourseEngagementProjectionRepository courseRepository;
    private final CourseEnrollmentProjectionRepository enrollmentRepository;
    private final SurveyPeriodRepository surveyPeriodRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public EngagementProjectionService(
            ProcessedEventRepository processedEventRepository,
            UserEngagementProjectionRepository userRepository,
            CourseEngagementProjectionRepository courseRepository,
            CourseEnrollmentProjectionRepository enrollmentRepository,
            SurveyPeriodRepository surveyPeriodRepository,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.processedEventRepository = processedEventRepository;
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.surveyPeriodRepository = surveyPeriodRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public boolean handleEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null || envelope.event_type() == null) {
            return false;
        }
        if (processedEventRepository.existsById(envelope.event_id())) {
            log.info("Evento duplicado ignorado en ms-engagement eventId={} type={}",
                    envelope.event_id(), envelope.event_type());
            return false;
        }

        Instant now = clock.instant();
        processedEventRepository.save(ProcessedEventEntity.of(envelope.event_id(), envelope.event_type(), now));

        Map<String, Object> payload = envelope.payload();
        if (payload == null) {
            return true;
        }

        switch (envelope.event_type()) {
            case "user.registered", "user.activated" -> handleUserRegistered(envelope, payload, now);
            case "course.created" -> handleCourseCreated(payload, now);
            case "course.activated" -> handleCourseStatus(payload, "ACTIVE", now);
            case "course.grades.confirmed" -> handleCourseGradesConfirmed(envelope, payload, now);
            case "course.archived" -> handleCourseArchived(envelope, payload, now);
            case "course.enrollment.validated", "course.enrollment.exception_granted" ->
                    handleEnrollmentActive(envelope.event_type(), payload, now);
            default -> log.debug("Evento sin proyeccion F4.1 type={}", envelope.event_type());
        }
        return true;
    }

    private void handleUserRegistered(EventEnvelope envelope, Map<String, Object> payload, Instant now) {
        UUID userId = readUuid(payload.get("user_id"));
        if (userId == null) {
            return;
        }
        String username = readString(payload.get("username"));
        String email = readString(payload.get("email"));
        String role = readString(payload.get("role"));
        Instant registeredAt = readInstant(payload.get("registered_at"));
        if (registeredAt == null) {
            registeredAt = envelope.occurred_at() != null ? envelope.occurred_at() : now;
        }

        final Instant effectiveReg = registeredAt;
        UserEngagementProjectionEntity entity = userRepository.findById(userId)
                .orElseGet(() -> UserEngagementProjectionEntity.create(userId, username, email, role, effectiveReg, now));
        entity.updateProfile(username, email, role, effectiveReg, now);
        userRepository.save(entity);
    }

    private void handleCourseCreated(Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        UUID professorId = readUuid(payload.get("professor_id"));
        String title = readString(payload.get("title"));
        String status = readString(payload.get("status"));

        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseGet(() -> CourseEngagementProjectionEntity.createStub(courseId, now));
        course.applyCourseDetails(professorId, title, status != null ? status : "DRAFT", now);
        courseRepository.save(course);
    }

    private void handleCourseStatus(Map<String, Object> payload, String status, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseGet(() -> CourseEngagementProjectionEntity.createStub(courseId, now));
        course.applyCourseDetails(null, null, status, now);
        courseRepository.save(course);
    }

    private void handleCourseGradesConfirmed(EventEnvelope envelope, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseGet(() -> CourseEngagementProjectionEntity.createStub(courseId, now));

        int totalStudents = readInt(payload.get("total_students"), 0);
        JsonNode statusCounts = payload.get("status_counts") != null
                ? objectMapper.valueToTree(payload.get("status_counts"))
                : objectMapper.createObjectNode();
        Instant confirmedAt = readInstant(payload.get("confirmed_at"));
        if (confirmedAt == null) {
            confirmedAt = envelope.occurred_at() != null ? envelope.occurred_at() : now;
        }
        course.markGradesConfirmed(statusCounts, totalStudents, confirmedAt, now);
        courseRepository.save(course);

        ensureClosingSurveyPeriod(courseId, course.getTitle(), confirmedAt, now);
    }

    private void handleCourseArchived(EventEnvelope envelope, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseGet(() -> CourseEngagementProjectionEntity.createStub(courseId, now));
        Instant archivedAt = readInstant(payload.get("archived_at"));
        if (archivedAt == null) {
            archivedAt = envelope.occurred_at() != null ? envelope.occurred_at() : now;
        }
        course.markArchived(archivedAt, now);
        courseRepository.save(course);

        ensureClosingSurveyPeriod(courseId, course.getTitle(), archivedAt, now);
    }

    private void handleEnrollmentActive(String eventType, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        if (courseId == null || studentUserId == null) {
            return;
        }
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseGet(() -> CourseEngagementProjectionEntity.createStub(courseId, now));
        courseRepository.save(course);

        String legajo = readString(payload.get("legajo"));
        String email = readString(payload.get("email"));
        String enrollmentStatus = "course.enrollment.exception_granted".equals(eventType)
                ? "EXCEPTION_GRANTED"
                : "VALIDATED";

        CourseEnrollmentProjectionEntity.CourseEnrollmentId pk =
                new CourseEnrollmentProjectionEntity.CourseEnrollmentId(courseId, studentUserId);
        CourseEnrollmentProjectionEntity enrollment = enrollmentRepository.findById(pk)
                .orElseGet(() -> CourseEnrollmentProjectionEntity.create(
                        courseId, studentUserId, legajo, email, enrollmentStatus, now));
        enrollment.updateEnrollment(legajo, email, enrollmentStatus);
        enrollmentRepository.save(enrollment);

        int count = (int) enrollmentRepository.countByIdCourseId(courseId);
        course.setEnrolledCount(Math.max(course.getEnrolledCount(), count), now);
        courseRepository.save(course);
    }

    private void ensureClosingSurveyPeriod(UUID courseId, String courseTitle, Instant opensAt, Instant now) {
        String scopeId = courseId.toString();
        if (surveyPeriodRepository.findBySurveyKindAndTargetScopeId(SurveyKind.COURSE_CLOSING, scopeId).isPresent()) {
            return;
        }
        String title = (courseTitle != null && !courseTitle.isBlank())
                ? "Encuesta CSAT de cierre: " + courseTitle
                : "Encuesta CSAT de cierre de curso";
        surveyPeriodRepository.save(SurveyPeriodEntity.create(
                SurveyKind.COURSE_CLOSING,
                scopeId,
                title,
                opensAt,
                null,
                now
        ));
    }

    private UUID readUuid(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(String.valueOf(raw).trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String readString(Object raw) {
        if (raw == null) {
            return null;
        }
        String str = String.valueOf(raw).trim();
        return str.isEmpty() ? null : str;
    }

    private int readInt(Object raw, int fallback) {
        if (raw instanceof Number n) {
            return n.intValue();
        }
        if (raw != null) {
            try {
                return Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private Instant readInstant(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(raw).trim());
        } catch (Exception ex) {
            return null;
        }
    }
}
