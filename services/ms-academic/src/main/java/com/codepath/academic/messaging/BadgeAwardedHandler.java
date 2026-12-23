package com.codepath.academic.messaging;

import com.codepath.academic.domain.model.ProcessedEventEntity;
import com.codepath.academic.domain.model.StudentCourseBadgeCacheEntity;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.ProcessedEventRepository;
import com.codepath.academic.domain.repository.StudentCourseBadgeCacheRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Component
public class BadgeAwardedHandler {

    private static final Logger log = LoggerFactory.getLogger(BadgeAwardedHandler.class);

    private final ProcessedEventRepository processedEventRepository;
    private final CourseRepository courseRepository;
    private final StudentCourseBadgeCacheRepository badgeCacheRepository;
    private final Clock clock;

    public BadgeAwardedHandler(
            ProcessedEventRepository processedEventRepository,
            CourseRepository courseRepository,
            StudentCourseBadgeCacheRepository badgeCacheRepository,
            Clock clock
    ) {
        this.processedEventRepository = processedEventRepository;
        this.courseRepository = courseRepository;
        this.badgeCacheRepository = badgeCacheRepository;
        this.clock = clock;
    }

    @Transactional
    public void handleEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null || envelope.payload() == null) {
            return;
        }
        if (processedEventRepository.existsById(envelope.event_id())) {
            return;
        }
        Instant now = clock.instant();
        processedEventRepository.save(ProcessedEventEntity.of(envelope.event_id(), envelope.event_type()));

        Map<String, Object> payload = envelope.payload();
        String courseRaw = payload.get("course_id") != null ? String.valueOf(payload.get("course_id")) : null;
        String userRaw = payload.get("user_id") != null ? String.valueOf(payload.get("user_id")) : null;
        String badgeCode = payload.get("badge_code") != null ? String.valueOf(payload.get("badge_code")).trim().toUpperCase() : null;
        if (courseRaw == null || userRaw == null || badgeCode == null || badgeCode.isBlank()) {
            return;
        }
        UUID courseId = UUID.fromString(courseRaw);
        UUID userId = UUID.fromString(userRaw);
        if (!courseRepository.existsById(courseId)) {
            log.warn("Curso {} no encontrado en ms-academic al sincronizar badge {}", courseId, badgeCode);
            return;
        }
        var id = new StudentCourseBadgeCacheEntity.BadgeCacheId(courseId, userId, badgeCode);
        if (!badgeCacheRepository.existsById(id)) {
            badgeCacheRepository.save(StudentCourseBadgeCacheEntity.create(courseId, userId, badgeCode, now));
        }
        log.info("Cache de insignia sincronizado courseId={} userId={} badge={}", courseId, userId, badgeCode);
    }
}
