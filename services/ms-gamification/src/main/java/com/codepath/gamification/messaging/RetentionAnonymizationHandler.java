package com.codepath.gamification.messaging;

import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Consumidor idempotente de retention.anonymization.executed en ms-gamification (PAR-16, RF-NFR-10).
 * Anonimiza PII de billeteras del curso preservando integridad historica del Ledger.
 */
@Component
public class RetentionAnonymizationHandler {

    private static final Logger log = LoggerFactory.getLogger(RetentionAnonymizationHandler.class);

    private final CourseStudentWalletRepository walletRepository;
    private final JdbcTemplate jdbcTemplate;

    public RetentionAnonymizationHandler(
            CourseStudentWalletRepository walletRepository,
            JdbcTemplate jdbcTemplate
    ) {
        this.walletRepository = walletRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public boolean handle(UUID eventId, Map<String, Object> payload) {
        Integer seen = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_events WHERE event_id = ?",
                Integer.class,
                eventId
        );
        if (seen != null && seen > 0) {
            return false;
        }
        Instant now = Instant.now();
        jdbcTemplate.update(
                "INSERT INTO processed_events (event_id, event_type, processed_at) VALUES (?, ?, ?)",
                eventId, "retention.anonymization.executed", java.sql.Timestamp.from(now)
        );
        UUID courseId = UUID.fromString(String.valueOf(payload.get("course_id")));
        String anonTag = String.valueOf(payload.getOrDefault("anon_tag", "ANON-" + courseId.toString().substring(0, 8)));

        List<CourseStudentWalletEntity> wallets = walletRepository.findByCourseId(courseId);
        for (CourseStudentWalletEntity wallet : wallets) {
            wallet.anonymizePii(anonTag, now);
        }
        walletRepository.saveAll(wallets);
        log.info("Billeteras anonimizadas (Ledger preservado) courseId={} count={}", courseId, wallets.size());
        return true;
    }
}
