package com.codepath.engagement.domain.service;

import com.codepath.engagement.domain.model.ChatChannelEntity;
import com.codepath.engagement.domain.model.ChatMessageReportEntity;
import com.codepath.engagement.domain.model.ChatModerationAppealEntity;
import com.codepath.engagement.domain.model.CourseEngagementProjectionEntity;
import com.codepath.engagement.domain.repository.ChatChannelRepository;
import com.codepath.engagement.domain.repository.ChatMessageReportRepository;
import com.codepath.engagement.domain.repository.ChatModerationAppealRepository;
import com.codepath.engagement.domain.repository.CourseEngagementProjectionRepository;
import com.codepath.engagement.infrastructure.chat.ChatContentSanitizer;
import com.codepath.engagement.infrastructure.chat.ChatMessageDocument;
import com.codepath.engagement.infrastructure.chat.ChatWebSocketHub;
import com.codepath.engagement.infrastructure.moderation.AiModerationClient;
import com.codepath.engagement.messaging.EngagementEventPublisher;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.Role;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chat interno WebSocket con aislamiento fisico chat_social/chat_academic,
 * moderacion sincrona previa a entrega, apelacion y reportes (RF-CHT-01..14).
 */
@Service
public class ChatService {

    private final ChatChannelRepository channelRepository;
    private final ChatModerationAppealRepository appealRepository;
    private final ChatMessageReportRepository reportRepository;
    private final CourseEngagementProjectionRepository courseRepository;
    private final MongoTemplate mongoTemplate;
    private final ChatContentSanitizer sanitizer;
    private final AiModerationClient moderationClient;
    private final ChatWebSocketHub wsHub;
    private final ChatPurgeService purgeService;
    private final EngagementEventPublisher eventPublisher;
    private final Clock clock;

    public ChatService(
            ChatChannelRepository channelRepository,
            ChatModerationAppealRepository appealRepository,
            ChatMessageReportRepository reportRepository,
            CourseEngagementProjectionRepository courseRepository,
            MongoTemplate mongoTemplate,
            ChatContentSanitizer sanitizer,
            AiModerationClient moderationClient,
            ChatWebSocketHub wsHub,
            ChatPurgeService purgeService,
            EngagementEventPublisher eventPublisher,
            Clock clock
    ) {
        this.channelRepository = channelRepository;
        this.appealRepository = appealRepository;
        this.reportRepository = reportRepository;
        this.courseRepository = courseRepository;
        this.mongoTemplate = mongoTemplate;
        this.sanitizer = sanitizer;
        this.moderationClient = moderationClient;
        this.wsHub = wsHub;
        this.purgeService = purgeService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public List<ChatChannelView> listOrEnsureCourseChannels(UUID courseId, AuthenticatedUser actor) {
        Instant now = clock.instant();
        channelRepository.findByCourseIdAndChannelTypeAndActiveTrue(courseId, "GROUP_ACADEMIC")
                .orElseGet(() -> channelRepository.save(ChatChannelEntity.create(
                        courseId, "GROUP_ACADEMIC", ChatPurgeService.COLLECTION_ACADEMIC,
                        "Canal academico del curso", null, null, now
                )));
        channelRepository.findByCourseIdAndChannelTypeAndActiveTrue(courseId, "GROUP_SOCIAL")
                .orElseGet(() -> channelRepository.save(ChatChannelEntity.create(
                        courseId, "GROUP_SOCIAL", ChatPurgeService.COLLECTION_SOCIAL,
                        "Canal social entre estudiantes", null, null, now
                )));

        return channelRepository.findByCourseIdAndActiveTrueOrderByCreatedAtAsc(courseId).stream()
                .filter(ch -> canAccessChannel(ch, actor))
                .map(ChatChannelView::from)
                .toList();
    }

    @Transactional
    public ChatChannelView openDirectChannel(UUID courseId, UUID targetUserId, String targetRole, AuthenticatedUser actor) {
        if (targetUserId == null || targetUserId.equals(actor.userId())) {
            throw DomainException.badRequest("INVALID_DM_TARGET", "Debes seleccionar otro participante para el mensaje directo.");
        }
        return channelRepository.findDirectChannel(courseId, actor.userId(), targetUserId)
                .map(ChatChannelView::from)
                .orElseGet(() -> {
                    boolean bothStudents = actor.role() == Role.ALUMNO && "ALUMNO".equalsIgnoreCase(targetRole);
                    String channelType = bothStudents ? "DM_SOCIAL" : "DM_ACADEMIC";
                    String collectionName = bothStudents ? ChatPurgeService.COLLECTION_SOCIAL : ChatPurgeService.COLLECTION_ACADEMIC;
                    ChatChannelEntity saved = channelRepository.save(ChatChannelEntity.create(
                            courseId, channelType, collectionName,
                            bothStudents ? "Mensaje directo social" : "Mensaje directo academico",
                            actor.userId(), targetUserId, clock.instant()
                    ));
                    return ChatChannelView.from(saved);
                });
    }

    @Transactional(readOnly = true)
    public List<ChatMessageView> listMessages(UUID channelId, AuthenticatedUser actor) {
        ChatChannelEntity channel = requireChannel(channelId);
        assertChannelAccess(channel, actor);

        Query query = Query.query(Criteria.where("channelId").is(channel.getId().toString()))
                .with(Sort.by(Sort.Direction.ASC, "sequenceNumber"));
        List<ChatMessageDocument> docs = mongoTemplate.find(query, ChatMessageDocument.class, channel.getCollectionName());

        return docs.stream()
                .filter(doc -> "DELIVERED".equals(doc.getDeliveryStatus())
                        || actor.userId().toString().equals(doc.getSenderUserId())
                        || actor.role() != Role.ALUMNO)
                .map(doc -> ChatMessageView.from(doc, channel.getCollectionName()))
                .toList();
    }

    @Transactional
    public ChatMessageView sendMessage(UUID channelId, SendMessageCommand command, AuthenticatedUser actor) {
        ChatChannelEntity channel = channelRepository.findByIdForUpdate(channelId)
                .orElseThrow(() -> DomainException.notFound("CHAT_CHANNEL_NOT_FOUND", "Canal de chat no encontrado."));
        assertChannelAccess(channel, actor);
        assertCourseNotArchived(channel.getCourseId());

        String cleanContent = sanitizer.validateAndTrim(command.content(), command.attachments());
        boolean mentionsAgent = cleanContent.toLowerCase().contains("@agente");
        if (mentionsAgent && ChatPurgeService.COLLECTION_SOCIAL.equals(channel.getCollectionName())) {
            throw DomainException.badRequest(
                    "AGENT_ONLY_IN_ACADEMIC_CHAT",
                    "Las menciones @agente solo estan habilitadas en canales academicos."
            );
        }

        String modContext = ChatPurgeService.COLLECTION_SOCIAL.equals(channel.getCollectionName())
                ? "CHAT_SOCIAL"
                : "CHAT_ACADEMIC";
        AiModerationClient.ModerationResult moderation = moderationClient.moderate(
                modContext, cleanContent, channel.getCourseId()
        );

        long seq = channel.nextSequenceNumber();
        channelRepository.save(channel);

        String status = moderation.allowed() ? "DELIVERED" : "BLOCKED_MODERATION";
        ChatMessageDocument doc = new ChatMessageDocument(
                UUID.randomUUID().toString(),
                channel.getId().toString(),
                channel.getCourseId().toString(),
                seq,
                actor.userId().toString(),
                actor.role().name(),
                cleanContent,
                command.replyToMessageId(),
                command.quoteText(),
                status,
                moderation.severity(),
                moderation.categories() != null ? moderation.categories() : List.of(),
                clock.instant()
        );
        mongoTemplate.save(doc, channel.getCollectionName());

        ChatMessageView view = ChatMessageView.from(doc, channel.getCollectionName());
        if (moderation.allowed()) {
            wsHub.broadcastMessage(channel.getId(), Map.of("type", "CHAT_MESSAGE", "payload", view));
            if (mentionsAgent && ChatPurgeService.COLLECTION_ACADEMIC.equals(channel.getCollectionName())) {
                AiModerationClient.RagAnswerResult rag = moderationClient.askRagAgent(channel.getCourseId(), cleanContent);
                StringBuilder replyText = new StringBuilder(rag.answer());
                if (rag.citations() != null && !rag.citations().isEmpty()) {
                    replyText.append("\nFuentes: ");
                    replyText.append(rag.citations().stream()
                            .map(c -> c.documentTitle() + " #" + c.chunkIndex())
                            .reduce((a, b) -> a + ", " + b).orElse(""));
                }
                long agentSeq = channel.nextSequenceNumber();
                channelRepository.save(channel);
                ChatMessageDocument agentDoc = new ChatMessageDocument(
                        UUID.randomUUID().toString(),
                        channel.getId().toString(),
                        channel.getCourseId().toString(),
                        agentSeq,
                        "00000000-0000-0000-0000-000000000000",
                        "AI_AGENT",
                        replyText.toString(),
                        doc.getId(),
                        cleanContent.length() > 120 ? cleanContent.substring(0, 120) : cleanContent,
                        "DELIVERED",
                        "NONE",
                        List.of(),
                        clock.instant()
                );
                mongoTemplate.save(agentDoc, ChatPurgeService.COLLECTION_ACADEMIC);
                wsHub.broadcastMessage(channel.getId(), Map.of(
                        "type", "CHAT_MESSAGE",
                        "payload", ChatMessageView.from(agentDoc, ChatPurgeService.COLLECTION_ACADEMIC)
                ));
            }
        }
        return view;
    }

    @Transactional
    public ChatAppealView createAppeal(UUID channelId, String messageId, String reason, AuthenticatedUser actor) {
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.length() < 3) {
            throw DomainException.badRequest("APPEAL_REASON_REQUIRED", "Debes indicar el motivo de la apelacion.");
        }
        ChatChannelEntity channel = requireChannel(channelId);
        ChatMessageDocument doc = requireMessage(channel, messageId);
        if (!actor.userId().toString().equals(doc.getSenderUserId())) {
            throw DomainException.forbidden("APPEAL_AUTHOR_ONLY", "Solo el autor del mensaje puede apelar la moderacion.");
        }
        if (!"BLOCKED_MODERATION".equals(doc.getDeliveryStatus())) {
            throw DomainException.conflict("MESSAGE_NOT_APPEALABLE", "Solo se pueden apelar mensajes bloqueados por moderacion.");
        }
        if (appealRepository.existsByMessageIdAndStatus(messageId, "OPEN")) {
            throw DomainException.conflict("APPEAL_ALREADY_OPEN", "Ya existe una apelacion abierta para este mensaje.");
        }

        ChatModerationAppealEntity saved = appealRepository.save(ChatModerationAppealEntity.open(
                channel.getCourseId(), channel.getId(), messageId,
                channel.getCollectionName(), actor.userId(), cleanReason, clock.instant()
        ));
        return ChatAppealView.from(saved, List.of());
    }

    @Transactional
    public ChatAppealView resolveAppeal(UUID appealId, String decision, String note, AuthenticatedUser actor) {
        requireStaff(actor);
        String cleanNote = note == null ? "" : note.trim();
        if (cleanNote.length() < 3) {
            throw DomainException.badRequest("RESOLUTION_NOTE_REQUIRED", "Debes registrar una nota de resolucion.");
        }
        ChatModerationAppealEntity appeal = appealRepository.findById(appealId)
                .orElseThrow(() -> DomainException.notFound("CHAT_APPEAL_NOT_FOUND", "Apelacion no encontrada."));
        if (!"OPEN".equals(appeal.getStatus())) {
            throw DomainException.conflict("APPEAL_ALREADY_RESOLVED", "Esta apelacion ya fue resuelta.");
        }

        Instant now = clock.instant();
        ChatChannelEntity channel = requireChannel(appeal.getChannelId());
        if ("APPROVE".equalsIgnoreCase(decision)) {
            appeal.resolve("APPROVED", cleanNote, actor.userId(), now);
            ChatMessageDocument doc = requireMessage(channel, appeal.getMessageId());
            doc.setDeliveryStatus("DELIVERED");
            mongoTemplate.save(doc, channel.getCollectionName());
            wsHub.broadcastMessage(channel.getId(), Map.of(
                    "type", "CHAT_MESSAGE",
                    "payload", ChatMessageView.from(doc, channel.getCollectionName())
            ));
        } else if ("REJECT".equalsIgnoreCase(decision)) {
            appeal.resolve("REJECTED", cleanNote, actor.userId(), now);
        } else {
            throw DomainException.badRequest("INVALID_APPEAL_DECISION", "Decision valida: APPROVE o REJECT.");
        }
        appealRepository.save(appeal);

        if (isCourseArchived(appeal.getCourseId())) {
            purgeService.purgeSocialChatForCourse(appeal.getCourseId(), "POST_ARCHIVE_APPEAL_RESOLVED");
        }
        return ChatAppealView.from(appeal, List.of());
    }

    @Transactional
    public ChatReportView reportMessage(UUID channelId, String messageId, String reason, AuthenticatedUser actor) {
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.length() < 3) {
            throw DomainException.badRequest("REPORT_REASON_REQUIRED", "Debes describir el motivo del reporte.");
        }
        ChatChannelEntity channel = requireChannel(channelId);
        assertChannelAccess(channel, actor);
        ChatMessageDocument doc = requireMessage(channel, messageId);

        ChatMessageReportEntity saved = reportRepository.save(ChatMessageReportEntity.open(
                channel.getCourseId(), channel.getId(), messageId,
                channel.getCollectionName(), doc.getSequenceNumber(), actor.userId(), cleanReason, clock.instant()
        ));
        eventPublisher.publishChatMessageReported(
                channel.getCourseId(), channel.getId(), messageId, saved.getId(), actor.userId()
        );
        return ChatReportView.from(saved, List.of());
    }

    @Transactional
    public ChatReportView resolveReport(UUID reportId, String decision, String note, AuthenticatedUser actor) {
        requireStaff(actor);
        String cleanNote = note == null ? "" : note.trim();
        if (cleanNote.length() < 3) {
            throw DomainException.badRequest("RESOLUTION_NOTE_REQUIRED", "Debes registrar una nota de resolucion.");
        }
        ChatMessageReportEntity report = reportRepository.findById(reportId)
                .orElseThrow(() -> DomainException.notFound("CHAT_REPORT_NOT_FOUND", "Reporte no encontrado."));
        if (!"OPEN".equals(report.getStatus())) {
            throw DomainException.conflict("REPORT_ALREADY_RESOLVED", "Este reporte ya fue resuelto.");
        }

        Instant now = clock.instant();
        if ("REMOVE".equalsIgnoreCase(decision)) {
            report.resolve("RESOLVED_REMOVE", cleanNote, actor.userId(), now);
            ChatChannelEntity channel = requireChannel(report.getChannelId());
            ChatMessageDocument doc = mongoTemplate.findById(report.getMessageId(), ChatMessageDocument.class, channel.getCollectionName());
            if (doc != null) {
                doc.setDeliveryStatus("REMOVED");
                mongoTemplate.save(doc, channel.getCollectionName());
            }
        } else if ("KEEP".equalsIgnoreCase(decision)) {
            report.resolve("RESOLVED_KEEP", cleanNote, actor.userId(), now);
        } else {
            throw DomainException.badRequest("INVALID_REPORT_DECISION", "Decision valida: KEEP o REMOVE.");
        }
        reportRepository.save(report);

        if (isCourseArchived(report.getCourseId())) {
            purgeService.purgeSocialChatForCourse(report.getCourseId(), "POST_ARCHIVE_REPORT_RESOLVED");
        }
        return ChatReportView.from(report, List.of());
    }

    @Transactional(readOnly = true)
    public ModerationQueueView getModerationQueue(UUID courseId, AuthenticatedUser actor) {
        requireStaff(actor);
        List<ChatAppealView> appeals = appealRepository.findByCourseIdAndStatusOrderByCreatedAtAsc(courseId, "OPEN").stream()
                .map(a -> ChatAppealView.from(a, loadContextForMessage(a.getChannelId(), a.getCollectionName(), a.getMessageId())))
                .toList();
        List<ChatReportView> reports = reportRepository.findByCourseIdAndStatusOrderByCreatedAtAsc(courseId, "OPEN").stream()
                .map(r -> ChatReportView.from(r, loadNeighborWindow(r.getChannelId(), r.getCollectionName(), r.getSequenceNumber())))
                .toList();
        return new ModerationQueueView(courseId, appeals, reports);
    }

    private List<ChatMessageView> loadContextForMessage(UUID channelId, String collectionName, String messageId) {
        ChatMessageDocument target = mongoTemplate.findById(messageId, ChatMessageDocument.class, collectionName);
        if (target == null) {
            return List.of();
        }
        return loadNeighborWindow(channelId, collectionName, target.getSequenceNumber());
    }

    private List<ChatMessageView> loadNeighborWindow(UUID channelId, String collectionName, long seq) {
        Query query = Query.query(
                Criteria.where("channelId").is(channelId.toString())
                        .and("sequenceNumber").gte(seq - 1).lte(seq + 1)
        ).with(Sort.by(Sort.Direction.ASC, "sequenceNumber"));
        return mongoTemplate.find(query, ChatMessageDocument.class, collectionName).stream()
                .map(d -> ChatMessageView.from(d, collectionName))
                .toList();
    }

    private ChatChannelEntity requireChannel(UUID channelId) {
        return channelRepository.findById(channelId)
                .orElseThrow(() -> DomainException.notFound("CHAT_CHANNEL_NOT_FOUND", "Canal de chat no encontrado."));
    }

    private ChatMessageDocument requireMessage(ChatChannelEntity channel, String messageId) {
        ChatMessageDocument doc = mongoTemplate.findById(messageId, ChatMessageDocument.class, channel.getCollectionName());
        if (doc == null || !channel.getId().toString().equals(doc.getChannelId())) {
            throw DomainException.notFound("CHAT_MESSAGE_NOT_FOUND", "Mensaje no encontrado.");
        }
        return doc;
    }

    private boolean canAccessChannel(ChatChannelEntity channel, AuthenticatedUser actor) {
        if (actor.role() == Role.ADMIN || actor.role() == Role.PROFESOR) {
            return channel.getChannelType().startsWith("GROUP_")
                    || actor.userId().equals(channel.getParticipantAId())
                    || actor.userId().equals(channel.getParticipantBId());
        }
        return channel.getChannelType().startsWith("GROUP_")
                || actor.userId().equals(channel.getParticipantAId())
                || actor.userId().equals(channel.getParticipantBId());
    }

    private void assertChannelAccess(ChatChannelEntity channel, AuthenticatedUser actor) {
        if (!canAccessChannel(channel, actor)) {
            throw DomainException.forbidden("CHAT_CHANNEL_FORBIDDEN", "No tenes acceso a este canal.");
        }
    }

    private void requireStaff(AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN && actor.role() != Role.PROFESOR) {
            throw DomainException.forbidden("CHAT_MODERATION_FORBIDDEN", "Solo ADMIN o PROFESOR pueden moderar el chat.");
        }
    }

    private boolean isCourseArchived(UUID courseId) {
        return courseRepository.findById(courseId)
                .map(c -> "ARCHIVED".equalsIgnoreCase(c.getCourseStatus()))
                .orElse(false);
    }

    private void assertCourseNotArchived(UUID courseId) {
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId).orElse(null);
        if (course != null && "ARCHIVED".equalsIgnoreCase(course.getCourseStatus())) {
            throw DomainException.conflict(
                    "COURSE_ARCHIVED_CHAT_READ_ONLY",
                    "El curso esta archivado: el chat se encuentra en modo solo lectura."
            );
        }
    }

    public record SendMessageCommand(
            String content,
            String replyToMessageId,
            String quoteText,
            List<?> attachments
    ) {
    }

    public record ChatChannelView(
            UUID id,
            UUID courseId,
            String channelType,
            String collectionName,
            String title,
            UUID participantAId,
            UUID participantBId,
            long lastSequenceNumber
    ) {
        public static ChatChannelView from(ChatChannelEntity e) {
            return new ChatChannelView(
                    e.getId(), e.getCourseId(), e.getChannelType(), e.getCollectionName(),
                    e.getTitle(), e.getParticipantAId(), e.getParticipantBId(), e.getLastSequenceNumber()
            );
        }
    }

    public record ChatMessageView(
            String id,
            String channelId,
            String courseId,
            String collectionName,
            long sequenceNumber,
            String senderUserId,
            String senderRole,
            String content,
            String replyToMessageId,
            String quoteText,
            String deliveryStatus,
            boolean blockedByModeration,
            boolean appealAllowed,
            String moderationSeverity,
            List<String> moderationCategories,
            Instant createdAt
    ) {
        public static ChatMessageView from(ChatMessageDocument d, String collectionName) {
            boolean blocked = "BLOCKED_MODERATION".equals(d.getDeliveryStatus());
            return new ChatMessageView(
                    d.getId(), d.getChannelId(), d.getCourseId(), collectionName, d.getSequenceNumber(),
                    d.getSenderUserId(), d.getSenderRole(), d.getContent(),
                    d.getReplyToMessageId(), d.getQuoteText(), d.getDeliveryStatus(),
                    blocked, blocked, d.getModerationSeverity(),
                    d.getModerationCategories() != null ? d.getModerationCategories() : List.of(),
                    d.getCreatedAt()
            );
        }
    }

    public record ChatAppealView(
            UUID id,
            UUID courseId,
            UUID channelId,
            String messageId,
            UUID authorUserId,
            String reason,
            String status,
            String resolutionNote,
            Instant createdAt,
            List<ChatMessageView> contextMessages
    ) {
        public static ChatAppealView from(ChatModerationAppealEntity e, List<ChatMessageView> ctx) {
            return new ChatAppealView(
                    e.getId(), e.getCourseId(), e.getChannelId(), e.getMessageId(),
                    e.getAuthorUserId(), e.getReason(), e.getStatus(), e.getResolutionNote(),
                    e.getCreatedAt(), ctx
            );
        }
    }

    public record ChatReportView(
            UUID id,
            UUID courseId,
            UUID channelId,
            String messageId,
            long sequenceNumber,
            UUID reporterUserId,
            String reason,
            String status,
            String resolutionNote,
            Instant createdAt,
            List<ChatMessageView> contextMessages
    ) {
        public static ChatReportView from(ChatMessageReportEntity e, List<ChatMessageView> ctx) {
            return new ChatReportView(
                    e.getId(), e.getCourseId(), e.getChannelId(), e.getMessageId(), e.getSequenceNumber(),
                    e.getReporterUserId(), e.getReason(), e.getStatus(), e.getResolutionNote(),
                    e.getCreatedAt(), ctx
            );
        }
    }

    public record ModerationQueueView(
            UUID courseId,
            List<ChatAppealView> openAppeals,
            List<ChatReportView> openReports
    ) {
    }
}
