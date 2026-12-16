package com.codepath.engagement.domain.service;

import com.codepath.engagement.domain.model.CourseEngagementProjectionEntity;
import com.codepath.engagement.domain.model.CourseEnrollmentProjectionEntity;
import com.codepath.engagement.domain.model.InAppNotificationEntity;
import com.codepath.engagement.domain.model.NotificationTemplateEntity;
import com.codepath.engagement.domain.model.UserEngagementProjectionEntity;
import com.codepath.engagement.domain.repository.CourseEngagementProjectionRepository;
import com.codepath.engagement.domain.repository.CourseEnrollmentProjectionRepository;
import com.codepath.engagement.domain.repository.InAppNotificationRepository;
import com.codepath.engagement.domain.repository.NotificationTemplateRepository;
import com.codepath.engagement.domain.repository.UserEngagementProjectionRepository;
import com.codepath.engagement.infrastructure.mail.TransactionalEmailSender;
import com.codepath.engagement.infrastructure.sse.SseNotificationHub;
import com.codepath.engagement.messaging.EventEnvelope;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Motor de notificaciones in-app/SSE por plantilla configurable por curso y envio SMTP
 * restringido estrictamente a registro y padron (RF-NOT-01..07).
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final String SSE_TICKET_PREFIX = "sse:ticket:";

    private final NotificationTemplateRepository templateRepository;
    private final InAppNotificationRepository notificationRepository;
    private final CourseEngagementProjectionRepository courseRepository;
    private final CourseEnrollmentProjectionRepository enrollmentRepository;
    private final UserEngagementProjectionRepository userRepository;
    private final EmailChannelPolicy emailChannelPolicy;
    private final TransactionalEmailSender emailSender;
    private final SseNotificationHub sseHub;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final long ticketTtlSeconds;

    public NotificationService(
            NotificationTemplateRepository templateRepository,
            InAppNotificationRepository notificationRepository,
            CourseEngagementProjectionRepository courseRepository,
            CourseEnrollmentProjectionRepository enrollmentRepository,
            UserEngagementProjectionRepository userRepository,
            EmailChannelPolicy emailChannelPolicy,
            TransactionalEmailSender emailSender,
            SseNotificationHub sseHub,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${app.sse.ticket-ttl-seconds:45}") long ticketTtlSeconds
    ) {
        this.templateRepository = templateRepository;
        this.notificationRepository = notificationRepository;
        this.courseRepository = courseRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.userRepository = userRepository;
        this.emailChannelPolicy = emailChannelPolicy;
        this.emailSender = emailSender;
        this.sseHub = sseHub;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.ticketTtlSeconds = ticketTtlSeconds;
    }

    public StreamTicketView issueStreamTicket(AuthenticatedUser actor) {
        String ticket = UUID.randomUUID().toString();
        try {
            ObjectNode node = objectMapper.createObjectNode();
            node.put("user_id", actor.userId().toString());
            node.put("role", actor.role().name());
            if (StringUtils.hasText(actor.email())) {
                node.put("email", actor.email());
            }
            if (StringUtils.hasText(actor.legajo())) {
                node.put("legajo", actor.legajo());
            }
            redisTemplate.opsForValue().set(
                    SSE_TICKET_PREFIX + ticket,
                    objectMapper.writeValueAsString(node),
                    Duration.ofSeconds(Math.max(10L, ticketTtlSeconds))
            );
            return new StreamTicketView(
                    ticket,
                    Math.max(10L, ticketTtlSeconds),
                    "/api/v1/engagement/notifications/stream?ticket=" + ticket
            );
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar ticket SSE en Redis", ex);
        }
    }

    public SseEmitter openStream(AuthenticatedUser actor) {
        long unreadCount = notificationRepository.countByRecipientUserIdAndActiveTrueAndReadFalse(actor.userId());
        return sseHub.subscribe(actor.userId(), unreadCount);
    }

    @Transactional(readOnly = true)
    public NotificationListView listMyNotifications(AuthenticatedUser actor, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<NotificationView> items = notificationRepository
                .findByRecipientUserIdAndActiveTrueOrderByCreatedAtDesc(actor.userId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(NotificationView::from)
                .toList();
        long unreadCount = notificationRepository.countByRecipientUserIdAndActiveTrueAndReadFalse(actor.userId());
        return new NotificationListView(items, unreadCount);
    }

    @Transactional
    public NotificationView markAsRead(UUID notificationId, AuthenticatedUser actor) {
        InAppNotificationEntity entity = notificationRepository
                .findByIdAndRecipientUserIdAndActiveTrue(notificationId, actor.userId())
                .orElseThrow(() -> DomainException.notFound("NOTIFICATION_NOT_FOUND", "Notificacion no encontrada."));
        entity.markRead(clock.instant());
        InAppNotificationEntity saved = notificationRepository.save(entity);
        long unreadCount = notificationRepository.countByRecipientUserIdAndActiveTrueAndReadFalse(actor.userId());
        sseHub.pushUnreadCount(actor.userId(), unreadCount);
        return NotificationView.from(saved);
    }

    @Transactional
    public MarkAllReadView markAllRead(AuthenticatedUser actor) {
        int updated = notificationRepository.markAllReadByRecipientUserId(actor.userId(), clock.instant());
        sseHub.pushUnreadCount(actor.userId(), 0L);
        return new MarkAllReadView(updated, 0L);
    }

    @Transactional(readOnly = true)
    public List<NotificationTemplateView> listCourseTemplates(UUID courseId, AuthenticatedUser actor) {
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        requireCourseTemplateManager(course, actor);

        Map<String, NotificationTemplateEntity> overrides = new HashMap<>();
        for (NotificationTemplateEntity custom : templateRepository.findByCourseIdOrderByEventTypeAsc(courseId)) {
            overrides.put(custom.getEventType(), custom);
        }

        List<NotificationTemplateView> result = new ArrayList<>();
        for (NotificationTemplateEntity global : templateRepository.findByCourseIdIsNullOrderByEventTypeAsc()) {
            NotificationTemplateEntity effective = overrides.getOrDefault(global.getEventType(), global);
            result.add(NotificationTemplateView.from(effective, overrides.containsKey(global.getEventType())));
        }
        return result;
    }

    @Transactional
    public NotificationTemplateView upsertCourseTemplate(
            UUID courseId,
            String eventType,
            String titleTemplate,
            String bodyTemplate,
            boolean enabled,
            AuthenticatedUser actor
    ) {
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        requireCourseTemplateManager(course, actor);

        templateRepository.findByCourseIdIsNullAndEventType(eventType)
                .orElseThrow(() -> DomainException.badRequest("TEMPLATE_EVENT_UNSUPPORTED",
                        "No existe plantilla configurable para el evento " + eventType));

        Instant now = clock.instant();
        NotificationTemplateEntity entity = templateRepository.findByCourseIdAndEventType(courseId, eventType)
                .map(existing -> {
                    existing.update(titleTemplate.trim(), bodyTemplate.trim(), enabled, actor.userId(), now);
                    return existing;
                })
                .orElseGet(() -> NotificationTemplateEntity.createCourseOverride(
                        courseId, eventType, titleTemplate.trim(), bodyTemplate.trim(), enabled, actor.userId(), now));

        NotificationTemplateEntity saved = templateRepository.save(entity);
        return NotificationTemplateView.from(saved, true);
    }

    public void dispatchDomainEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null || envelope.event_type() == null || envelope.payload() == null) {
            return;
        }
        Map<String, Object> payload = envelope.payload();
        String eventType = envelope.event_type();

        switch (eventType) {
            case "user.activation.requested" -> handleActivationRequested(envelope.event_id(), payload);
            case "course.enrollment.validated" -> handleEnrollmentValidated(envelope.event_id(), payload);
            case "course.enrollment.pending" -> handleEnrollmentPending(envelope.event_id(), payload);
            case "course.enrollment.exception_granted" -> handleEnrollmentExceptionGranted(envelope.event_id(), payload);
            case "challenge.published" -> handleChallengePublished(payload);
            case "ranking.zone.changed" -> handleRankingZoneChanged(payload);
            case "ai.jailbreak.detected" -> handleAiAlert("ai.jailbreak.detected", "ALERT", payload);
            case "ai.calibration.alert" -> handleAiAlert("ai.calibration.alert", "WARNING", payload);
            case "course.grades.confirmed" -> handleCourseBroadcast("course.grades.confirmed", payload, false);
            case "course.archived" -> handleCourseBroadcast("course.archived", payload, true);
            default -> {
                // Otros eventos de proyeccion no emiten notificacion
            }
        }
    }

    private void handleActivationRequested(UUID eventId, Map<String, Object> payload) {
        String email = readString(payload.get("email"));
        String activationUrl = readString(payload.get("activation_url"));
        String firstName = readString(payload.get("first_name"));
        if (!StringUtils.hasText(email) || !StringUtils.hasText(activationUrl)) {
            return;
        }
        String greeting = StringUtils.hasText(firstName) ? "Hola " + firstName + "," : "Hola,";
        String body = """
                %s

                Para activar tu cuenta en CodePath ingresa al siguiente enlace:
                %s

                Si no solicitaste este registro podes ignorar este mensaje.
                """.formatted(greeting, activationUrl);
        emailSender.sendIfAllowed(eventId, "user.activation.requested", email, "Activa tu cuenta en CodePath", body);
    }

    private void handleEnrollmentValidated(UUID eventId, Map<String, Object> payload) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentId = readUuid(payload.get("user_id"));
        if (courseId == null || studentId == null) {
            return;
        }
        RenderedMessage rendered = renderForCourse(courseId, "course.enrollment.validated", Map.of(
                "courseTitle", resolveCourseTitle(courseId),
                "legajo", safeText(readString(payload.get("legajo")), "s/d")
        ));
        if (rendered.enabled()) {
            createAndPush(studentId, courseId, "course.enrollment.validated", "INFO", rendered, metadata(payload));
        }
        String email = resolveEmail(payload.get("email"), studentId);
        if (emailChannelPolicy.isEmailAllowed("course.enrollment.validated")) {
            emailSender.sendIfAllowed(eventId, "course.enrollment.validated", email, rendered.title(), rendered.body());
        }
    }

    private void handleEnrollmentPending(UUID eventId, Map<String, Object> payload) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        UUID professorId = readUuid(payload.get("professor_id"));
        if (professorId == null) {
            professorId = courseRepository.findById(courseId)
                    .map(CourseEngagementProjectionEntity::getProfessorId)
                    .orElse(null);
        }
        RenderedMessage rendered = renderForCourse(courseId, "course.enrollment.pending", Map.of(
                "courseTitle", resolveCourseTitle(courseId),
                "legajo", safeText(readString(payload.get("legajo")), "s/d")
        ));
        if (rendered.enabled() && professorId != null) {
            createAndPush(professorId, courseId, "course.enrollment.pending", "WARNING", rendered, metadata(payload));
        }
        String professorEmail = professorId != null ? resolveEmail(null, professorId) : null;
        String recipientEmail = StringUtils.hasText(professorEmail)
                ? professorEmail
                : readString(payload.get("email"));
        if (StringUtils.hasText(recipientEmail)) {
            emailSender.sendIfAllowed(eventId, "course.enrollment.pending", recipientEmail, rendered.title(), rendered.body());
        }
    }

    private void handleEnrollmentExceptionGranted(UUID eventId, Map<String, Object> payload) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentId = readUuid(payload.get("user_id"));
        if (courseId == null || studentId == null) {
            return;
        }
        RenderedMessage rendered = renderForCourse(courseId, "course.enrollment.exception_granted", Map.of(
                "courseTitle", resolveCourseTitle(courseId),
                "legajo", safeText(readString(payload.get("legajo")), "s/d")
        ));
        if (rendered.enabled()) {
            createAndPush(studentId, courseId, "course.enrollment.exception_granted", "INFO", rendered, metadata(payload));
        }
        String email = resolveEmail(payload.get("email"), studentId);
        emailSender.sendIfAllowed(eventId, "course.enrollment.exception_granted", email, rendered.title(), rendered.body());
    }

    private void handleChallengePublished(Map<String, Object> payload) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        RenderedMessage rendered = renderForCourse(courseId, "challenge.published", Map.of(
                "courseTitle", resolveCourseTitle(courseId),
                "challengeTitle", safeText(readString(payload.get("title")), "Nuevo desafio"),
                "customMessage", safeText(readString(payload.get("custom_message")), "")
        ));
        if (!rendered.enabled()) {
            return;
        }
        JsonNode meta = metadata(payload);
        for (CourseEnrollmentProjectionEntity enrollment : enrollmentRepository.findByIdCourseId(courseId)) {
            createAndPush(enrollment.getStudentUserId(), courseId, "challenge.published", "INFO", rendered, meta);
        }
    }

    private void handleRankingZoneChanged(Map<String, Object> payload) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentId = readUuid(payload.get("user_id"));
        if (courseId == null || studentId == null) {
            return;
        }
        RenderedMessage rendered = renderForCourse(courseId, "ranking.zone.changed", Map.of(
                "courseTitle", resolveCourseTitle(courseId),
                "newZone", safeText(readString(payload.get("new_zone")), safeText(readString(payload.get("zone")), "TOP"))
        ));
        if (rendered.enabled()) {
            createAndPush(studentId, courseId, "ranking.zone.changed", "INFO", rendered, metadata(payload));
        }
    }

    private void handleAiAlert(String eventType, String severity, Map<String, Object> payload) {
        UUID courseId = readUuid(payload.get("course_id"));
        RenderedMessage rendered = renderForCourse(courseId, eventType, Map.of(
                "courseTitle", courseId != null ? resolveCourseTitle(courseId) : "CodePath"
        ));
        if (!rendered.enabled()) {
            return;
        }
        Set<UUID> recipients = new LinkedHashSet<>();
        if (courseId != null) {
            courseRepository.findById(courseId)
                    .map(CourseEngagementProjectionEntity::getProfessorId)
                    .ifPresent(recipients::add);
        }
        for (UserEngagementProjectionEntity admin : userRepository.findByRoleIgnoreCase("ADMIN")) {
            recipients.add(admin.getUserId());
        }
        JsonNode meta = metadata(payload);
        for (UUID recipientId : recipients) {
            createAndPush(recipientId, courseId, eventType, severity, rendered, meta);
        }
    }

    private void handleCourseBroadcast(String eventType, Map<String, Object> payload, boolean includeProfessor) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        RenderedMessage rendered = renderForCourse(courseId, eventType, Map.of(
                "courseTitle", resolveCourseTitle(courseId)
        ));
        if (!rendered.enabled()) {
            return;
        }
        Set<UUID> recipients = new LinkedHashSet<>();
        for (CourseEnrollmentProjectionEntity enrollment : enrollmentRepository.findByIdCourseId(courseId)) {
            recipients.add(enrollment.getStudentUserId());
        }
        if (includeProfessor) {
            courseRepository.findById(courseId)
                    .map(CourseEngagementProjectionEntity::getProfessorId)
                    .ifPresent(recipients::add);
        }
        JsonNode meta = metadata(payload);
        for (UUID recipientId : recipients) {
            createAndPush(recipientId, courseId, eventType, "INFO", rendered, meta);
        }
    }

    private void createAndPush(
            UUID recipientUserId,
            UUID courseId,
            String eventType,
            String severity,
            RenderedMessage rendered,
            JsonNode metadataJson
    ) {
        if (recipientUserId == null) {
            return;
        }
        InAppNotificationEntity saved = notificationRepository.save(InAppNotificationEntity.create(
                recipientUserId,
                courseId,
                eventType,
                severity,
                rendered.title(),
                rendered.body(),
                metadataJson,
                clock.instant()
        ));
        long unreadCount = notificationRepository.countByRecipientUserIdAndActiveTrueAndReadFalse(recipientUserId);
        try {
            sseHub.pushNotification(recipientUserId, NotificationView.from(saved), unreadCount);
        } catch (Exception ex) {
            log.debug("No se pudo enviar evento SSE a recipient={}: {}", recipientUserId, ex.getMessage());
        }
    }

    private RenderedMessage renderForCourse(UUID courseId, String eventType, Map<String, String> vars) {
        Optional<NotificationTemplateEntity> custom = courseId != null
                ? templateRepository.findByCourseIdAndEventType(courseId, eventType)
                : Optional.empty();
        NotificationTemplateEntity template = custom
                .or(() -> templateRepository.findByCourseIdIsNullAndEventType(eventType))
                .orElse(null);
        if (template == null) {
            return new RenderedMessage(true, eventType, eventType);
        }
        if (!template.isEnabled()) {
            return new RenderedMessage(false, template.getTitleTemplate(), template.getBodyTemplate());
        }
        String title = applyPlaceholders(template.getTitleTemplate(), vars);
        String body = applyPlaceholders(template.getBodyTemplate(), vars);
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }
        return new RenderedMessage(true, title, body);
    }

    private String applyPlaceholders(String template, Map<String, String> vars) {
        String rendered = template != null ? template : "";
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            String value = entry.getValue() != null ? entry.getValue() : "";
            rendered = rendered.replace("{{" + entry.getKey() + "}}", value);
        }
        return rendered.trim();
    }

    private void requireCourseTemplateManager(CourseEngagementProjectionEntity course, AuthenticatedUser actor) {
        if (actor.role() == Role.ADMIN) {
            return;
        }
        if (actor.role() != Role.PROFESOR) {
            throw DomainException.forbidden("FORBIDDEN", "Solo profesor titular o ADMIN pueden editar plantillas.");
        }
        if (course.getProfessorId() != null && !actor.userId().equals(course.getProfessorId())) {
            throw DomainException.forbidden("FORBIDDEN", "No tenes permisos sobre este curso.");
        }
    }

    private String resolveCourseTitle(UUID courseId) {
        return courseRepository.findById(courseId)
                .map(CourseEngagementProjectionEntity::getTitle)
                .filter(StringUtils::hasText)
                .orElse("Curso " + courseId.toString().substring(0, 8));
    }

    private String resolveEmail(Object payloadEmail, UUID userId) {
        String direct = readString(payloadEmail);
        if (StringUtils.hasText(direct)) {
            return direct;
        }
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId)
                .map(UserEngagementProjectionEntity::getEmail)
                .filter(StringUtils::hasText)
                .orElse(null);
    }

    private JsonNode metadata(Map<String, Object> payload) {
        ObjectNode node = objectMapper.createObjectNode();
        if (payload.get("course_id") != null) {
            node.put("courseId", String.valueOf(payload.get("course_id")));
        }
        if (payload.get("challenge_id") != null) {
            node.put("challengeId", String.valueOf(payload.get("challenge_id")));
        }
        if (payload.get("roadmap_node_id") != null) {
            node.put("roadmapNodeId", String.valueOf(payload.get("roadmap_node_id")));
        }
        return node;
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
        String value = String.valueOf(raw).trim();
        return value.isEmpty() ? null : value;
    }

    private String safeText(String val, String fallback) {
        return StringUtils.hasText(val) ? val : fallback;
    }

    private record RenderedMessage(boolean enabled, String title, String body) {
    }

    public record StreamTicketView(String ticket, long expiresInSeconds, String streamPath) {
    }

    public record NotificationView(
            UUID id,
            UUID courseId,
            String eventType,
            String severity,
            String title,
            String message,
            JsonNode metadata,
            boolean read,
            Instant readAt,
            Instant createdAt
    ) {
        public static NotificationView from(InAppNotificationEntity entity) {
            return new NotificationView(
                    entity.getId(),
                    entity.getCourseId(),
                    entity.getEventType(),
                    entity.getSeverity(),
                    entity.getTitle(),
                    entity.getMessage(),
                    entity.getMetadataJson(),
                    entity.isRead(),
                    entity.getReadAt(),
                    entity.getCreatedAt()
            );
        }
    }

    public record NotificationListView(List<NotificationView> items, long unreadCount) {
    }

    public record MarkAllReadView(int updatedCount, long unreadCount) {
    }

    public record NotificationTemplateView(
            UUID id,
            UUID courseId,
            String eventType,
            String titleTemplate,
            String bodyTemplate,
            boolean enabled,
            boolean customized,
            Instant updatedAt
    ) {
        public static NotificationTemplateView from(NotificationTemplateEntity entity, boolean customized) {
            return new NotificationTemplateView(
                    entity.getId(),
                    entity.getCourseId(),
                    entity.getEventType(),
                    entity.getTitleTemplate(),
                    entity.getBodyTemplate(),
                    entity.isEnabled(),
                    customized,
                    entity.getUpdatedAt()
            );
        }
    }
}
