package com.codepath.engagement.messaging;

import com.codepath.engagement.domain.service.ChatPurgeService;
import com.mongodb.client.result.UpdateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Consumidor idempotente de retention.anonymization.executed en ms-engagement (PAR-16, RF-NFR-10).
 * Anonimiza chat_academic sin tocar db_surveys_anon (anonimato estructural intacto).
 */
@Component
public class RetentionAnonymizationHandler {

    private static final Logger log = LoggerFactory.getLogger(RetentionAnonymizationHandler.class);

    private final MongoTemplate mongoTemplate;
    private final JdbcTemplate jdbcTemplate;

    public RetentionAnonymizationHandler(MongoTemplate mongoTemplate, JdbcTemplate jdbcTemplate) {
        this.mongoTemplate = mongoTemplate;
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

        Query query = Query.query(Criteria.where("courseId").is(courseId.toString()));
        Update update = new Update()
                .set("senderUserId", anonTag)
                .set("content", "[ANONYMIZED]")
                .set("anonymized", true);
        UpdateResult result = mongoTemplate.updateMulti(query, update, ChatPurgeService.COLLECTION_ACADEMIC);

        Integer existingTomb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM chat_purge_tombstones WHERE course_id = ?",
                Integer.class,
                courseId
        );
        if (existingTomb == null || existingTomb == 0) {
            jdbcTemplate.update(
                    "INSERT INTO chat_purge_tombstones (course_id, purged_messages, reason, purged_at) VALUES (?, ?, ?, ?)",
                    courseId, (int) result.getModifiedCount(), "PAR-16 retention anonymization", java.sql.Timestamp.from(now)
            );
        }
        log.info("chat_academic anonimizado courseId={} modified={} (db_surveys_anon intacta)",
                courseId, result.getModifiedCount());
        return true;
    }
}
