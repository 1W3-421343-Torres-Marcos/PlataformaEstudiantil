package com.codepath.academic.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Consumidor idempotente de retention.anonymization.executed en ms-academic (PAR-16, RF-NFR-10).
 * Anonimiza PII del padron y codigo fuente de entregas del curso, dejando tombstone anti-resurreccion.
 */
@Component
public class RetentionAnonymizationHandler {

    private static final Logger log = LoggerFactory.getLogger(RetentionAnonymizationHandler.class);

    private final JdbcTemplate jdbcTemplate;

    public RetentionAnonymizationHandler(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public boolean handle(UUID eventId, Map<String, Object> payload) {
        Integer existingEvent = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_events WHERE event_id = ?",
                Integer.class,
                eventId
        );
        if (existingEvent != null && existingEvent > 0) {
            return false;
        }
        UUID courseId = UUID.fromString(String.valueOf(payload.get("course_id")));
        String anonTag = String.valueOf(payload.getOrDefault("anon_tag", "ANON-" + courseId.toString().substring(0, 8)));
        String reason = String.valueOf(payload.getOrDefault("reason", "PAR-16 retention decision"));

        jdbcTemplate.update(
                "INSERT INTO processed_events (event_id, event_type, processed_at) VALUES (?, ?, ?)",
                eventId, "retention.anonymization.executed", java.sql.Timestamp.from(Instant.now())
        );

        Integer existingTomb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM academic_retention_tombstones WHERE course_id = ?",
                Integer.class,
                courseId
        );
        if (existingTomb != null && existingTomb > 0) {
            return true;
        }

        int rosterCount = jdbcTemplate.update(
                "UPDATE course_roster_entries SET legajo = ?, email = ? WHERE course_id = ?",
                anonTag, anonTag.toLowerCase() + "@anonymized.invalid", courseId
        );
        int enrollmentCount = jdbcTemplate.update(
                "UPDATE course_enrollments SET legajo = ?, email = ? WHERE course_id = ?",
                anonTag, anonTag.toLowerCase() + "@anonymized.invalid", courseId
        );
        int subCount = jdbcTemplate.update(
                "UPDATE challenge_submissions SET source_code = '[ANONYMIZED]' WHERE course_id = ? AND source_code IS NOT NULL",
                courseId
        );

        jdbcTemplate.update(
                "INSERT INTO academic_retention_tombstones (course_id, anon_tag, reason, anonymized_roster_rows, anonymized_submissions, executed_at) VALUES (?, ?, ?, ?, ?, ?)",
                courseId, anonTag, reason, rosterCount + enrollmentCount, subCount, java.sql.Timestamp.from(Instant.now())
        );
        log.info("Anonimizacion academica aplicada courseId={} roster={} submissions={}",
                courseId, rosterCount + enrollmentCount, subCount);
        return true;
    }
}
