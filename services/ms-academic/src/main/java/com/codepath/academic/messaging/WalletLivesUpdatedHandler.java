package com.codepath.academic.messaging;

import com.codepath.academic.domain.model.ProcessedEventEntity;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.repository.ProcessedEventRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

/**
 * Consumidor idempotente (por event_id) de wallet.lives.updated emitido por ms-gamification.
 */
@Component
public class WalletLivesUpdatedHandler {

    private static final Logger log = LoggerFactory.getLogger(WalletLivesUpdatedHandler.class);

    private final ProcessedEventRepository processedEventRepository;
    private final StudentCourseXpRepository xpRepository;
    private final Clock clock;

    public WalletLivesUpdatedHandler(
            ProcessedEventRepository processedEventRepository,
            StudentCourseXpRepository xpRepository,
            Clock clock
    ) {
        this.processedEventRepository = processedEventRepository;
        this.xpRepository = xpRepository;
        this.clock = clock;
    }

    @Transactional
    public boolean handleEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null) {
            return false;
        }
        if (processedEventRepository.existsById(envelope.event_id())) {
            log.info("Evento wallet.lives.updated duplicado ignorado eventId={}", envelope.event_id());
            return false;
        }
        processedEventRepository.save(ProcessedEventEntity.of(envelope.event_id(), envelope.event_type()));

        Map<String, Object> payload = envelope.payload();
        if (payload == null || payload.get("course_id") == null || payload.get("user_id") == null) {
            return false;
        }

        UUID courseId = UUID.fromString(String.valueOf(payload.get("course_id")));
        UUID studentUserId = UUID.fromString(String.valueOf(payload.get("user_id")));
        int currentLives = ((Number) payload.get("current_lives")).intValue();
        boolean recoveryRequired = Boolean.TRUE.equals(payload.get("recovery_required"));
        long walletVersion = ((Number) payload.get("wallet_version")).longValue();

        StudentCourseXpEntity entity = xpRepository
                .findById(new StudentCourseXpEntity.StudentCourseXpId(courseId, studentUserId))
                .orElseGet(() -> StudentCourseXpEntity.create(courseId, studentUserId, 0, clock.instant()));

        boolean applied = entity.applyAuthoritativeLives(currentLives, recoveryRequired, walletVersion, clock.instant());
        if (applied) {
            xpRepository.save(entity);
            log.info("Cache vidas sincronizado desde ms-gamification courseId={} userId={} currentLives={} recoveryRequired={} version={}",
                    courseId, studentUserId, currentLives, recoveryRequired, walletVersion);
        } else {
            log.info("Evento wallet.lives.updated fuera de orden ignorado courseId={} userId={} incomingVersion={} storedVersion={}",
                    courseId, studentUserId, walletVersion, entity.getWalletVersion());
        }
        return applied;
    }
}
