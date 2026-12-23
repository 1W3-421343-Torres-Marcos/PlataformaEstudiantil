package com.codepath.engagement.domain.service;

import com.codepath.engagement.domain.model.ChatChannelEntity;
import com.codepath.engagement.domain.model.ChatMessageReportEntity;
import com.codepath.engagement.domain.model.ChatModerationAppealEntity;
import com.codepath.engagement.domain.model.ChatPurgeAuditEntity;
import com.codepath.engagement.domain.model.ChatPurgeTombstoneEntity;
import com.codepath.engagement.domain.repository.ChatChannelRepository;
import com.codepath.engagement.domain.repository.ChatMessageReportRepository;
import com.codepath.engagement.domain.repository.ChatModerationAppealRepository;
import com.codepath.engagement.domain.repository.ChatPurgeAuditRepository;
import com.codepath.engagement.domain.repository.ChatPurgeTombstoneRepository;
import com.codepath.engagement.infrastructure.chat.ChatMessageDocument;
import com.codepath.engagement.messaging.EngagementEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Purga fisica EXCLUSIVA de chat_social al archivar el curso (RF-CHT-08, RF-NFR-01).
 * Conserva mensajes reportados, apelaciones abiertas y severidad MEDIUM/HIGH con ±1 vecino
 * por sequenceNumber; registra tombstones en db_engagement. chat_academic NUNCA se purga.
 */
@Service
public class ChatPurgeService {

    public static final String COLLECTION_SOCIAL = "chat_social";
    public static final String COLLECTION_ACADEMIC = "chat_academic";

    private static final Logger log = LoggerFactory.getLogger(ChatPurgeService.class);

    private final ChatChannelRepository channelRepository;
    private final ChatMessageReportRepository reportRepository;
    private final ChatModerationAppealRepository appealRepository;
    private final ChatPurgeTombstoneRepository tombstoneRepository;
    private final ChatPurgeAuditRepository auditRepository;
    private final MongoTemplate mongoTemplate;
    private final EngagementEventPublisher eventPublisher;
    private final Clock clock;

    public ChatPurgeService(
            ChatChannelRepository channelRepository,
            ChatMessageReportRepository reportRepository,
            ChatModerationAppealRepository appealRepository,
            ChatPurgeTombstoneRepository tombstoneRepository,
            ChatPurgeAuditRepository auditRepository,
            MongoTemplate mongoTemplate,
            EngagementEventPublisher eventPublisher,
            Clock clock
    ) {
        this.channelRepository = channelRepository;
        this.reportRepository = reportRepository;
        this.appealRepository = appealRepository;
        this.tombstoneRepository = tombstoneRepository;
        this.auditRepository = auditRepository;
        this.mongoTemplate = mongoTemplate;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public PurgeSummary purgeSocialChatForCourse(UUID courseId, String triggerReason) {
        Instant now = clock.instant();
        List<ChatChannelEntity> socialChannels =
                channelRepository.findByCourseIdAndCollectionNameAndActiveTrue(courseId, COLLECTION_SOCIAL);

        long totalPurged = 0L;
        long totalRetained = 0L;

        for (ChatChannelEntity channel : socialChannels) {
            List<ChatMessageDocument> docs = mongoTemplate.find(
                    Query.query(Criteria.where("channelId").is(channel.getId().toString())),
                    ChatMessageDocument.class,
                    COLLECTION_SOCIAL
            );
            if (docs.isEmpty()) {
                continue;
            }

            Set<Long> anchors = collectRetentionAnchors(channel.getId(), docs);
            Set<Long> retainedSequences = expandNeighborWindow(anchors);

            List<ChatMessageDocument> toPurge = docs.stream()
                    .filter(doc -> !retainedSequences.contains(doc.getSequenceNumber()))
                    .toList();

            long retainedHere = docs.size() - toPurge.size();
            totalRetained += retainedHere;

            if (!toPurge.isEmpty()) {
                List<String> purgeIds = toPurge.stream().map(ChatMessageDocument::getId).toList();
                for (ChatMessageDocument doc : toPurge) {
                    if (!tombstoneRepository.existsByPurgedMessageId(doc.getId())) {
                        tombstoneRepository.save(ChatPurgeTombstoneEntity.of(
                                courseId, channel.getId(), doc.getId(), doc.getSequenceNumber(), now
                        ));
                    }
                }
                mongoTemplate.remove(
                        Query.query(Criteria.where("_id").in(purgeIds)),
                        ChatMessageDocument.class,
                        COLLECTION_SOCIAL
                );
                totalPurged += toPurge.size();
            }
        }

        auditRepository.save(ChatPurgeAuditEntity.of(courseId, triggerReason, totalPurged, totalRetained, now));
        eventPublisher.publishChatSocialPurged(courseId, triggerReason, totalPurged, totalRetained);
        log.info("Purga fisica chat_social ejecutada courseId={} reason={} purged={} retained={}",
                courseId, triggerReason, totalPurged, totalRetained);
        return new PurgeSummary(courseId, triggerReason, totalPurged, totalRetained);
    }

    private Set<Long> collectRetentionAnchors(UUID channelId, List<ChatMessageDocument> docs) {
        Set<Long> anchors = new HashSet<>();

        for (ChatMessageReportEntity report : reportRepository.findByChannelIdAndStatus(channelId, "OPEN")) {
            anchors.add(report.getSequenceNumber());
        }

        Set<String> openAppealMessageIds = new HashSet<>();
        for (ChatModerationAppealEntity appeal : appealRepository.findByChannelIdAndStatus(channelId, "OPEN")) {
            openAppealMessageIds.add(appeal.getMessageId());
        }

        for (ChatMessageDocument doc : docs) {
            if (openAppealMessageIds.contains(doc.getId())) {
                anchors.add(doc.getSequenceNumber());
            }
            String sev = doc.getModerationSeverity() == null ? "" : doc.getModerationSeverity().toUpperCase();
            if ("MEDIUM".equals(sev) || "HIGH".equals(sev)) {
                anchors.add(doc.getSequenceNumber());
            }
        }
        return anchors;
    }

    private Set<Long> expandNeighborWindow(Set<Long> anchors) {
        Set<Long> retained = new HashSet<>();
        for (Long seq : anchors) {
            retained.add(seq - 1);
            retained.add(seq);
            retained.add(seq + 1);
        }
        return retained;
    }

    public record PurgeSummary(UUID courseId, String triggerReason, long purgedCount, long retainedCount) {
    }
}
