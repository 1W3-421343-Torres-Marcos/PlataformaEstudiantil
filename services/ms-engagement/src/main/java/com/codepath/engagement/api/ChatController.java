package com.codepath.engagement.api;

import com.codepath.engagement.domain.service.ChatService;
import com.codepath.engagement.domain.service.ChatService.ChatAppealView;
import com.codepath.engagement.domain.service.ChatService.ChatChannelView;
import com.codepath.engagement.domain.service.ChatService.ChatMessageView;
import com.codepath.engagement.domain.service.ChatService.ChatReportView;
import com.codepath.engagement.domain.service.ChatService.ModerationQueueView;
import com.codepath.engagement.domain.service.ChatService.SendMessageCommand;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/engagement")
public class ChatController {

    public static final String WS_TICKET_PREFIX = "ws:ticket:";

    private final ChatService chatService;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final long wsTicketTtlSeconds;

    public ChatController(
            ChatService chatService,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${app.ws.ticket-ttl-seconds:45}") long wsTicketTtlSeconds
    ) {
        this.chatService = chatService;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.wsTicketTtlSeconds = wsTicketTtlSeconds;
    }

    @PostMapping("/chat/ws-ticket")
    public WsTicketResponse createWsTicket(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) throws Exception {
        String ticket = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user_id", actor.userId().toString());
        payload.put("role", actor.role().name());
        if (actor.email() != null) {
            payload.put("email", actor.email());
        }
        if (actor.legajo() != null) {
            payload.put("legajo", actor.legajo());
        }
        String json = objectMapper.writeValueAsString(payload);
        redisTemplate.opsForValue().set(WS_TICKET_PREFIX + ticket, json, Duration.ofSeconds(wsTicketTtlSeconds));
        return new WsTicketResponse(ticket, Instant.now().plusSeconds(wsTicketTtlSeconds));
    }

    @GetMapping("/courses/{courseId}/chat/channels")
    public List<ChatChannelView> listChannels(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.listOrEnsureCourseChannels(courseId, actor);
    }

    @PostMapping("/courses/{courseId}/chat/dm")
    public ChatChannelView openDirectChannel(
            @PathVariable UUID courseId,
            @RequestBody OpenDmRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.openDirectChannel(courseId, req.targetUserId(), req.targetRole(), actor);
    }

    @GetMapping("/chat/channels/{channelId}/messages")
    public List<ChatMessageView> listMessages(
            @PathVariable UUID channelId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.listMessages(channelId, actor);
    }

    @PostMapping("/chat/channels/{channelId}/messages")
    public ChatMessageView sendMessage(
            @PathVariable UUID channelId,
            @RequestBody SendMessageRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.sendMessage(
                channelId,
                new SendMessageCommand(req.content(), req.replyToMessageId(), req.quoteText(), req.attachments()),
                actor
        );
    }

    @PostMapping("/chat/appeals")
    public ChatAppealView createAppeal(
            @RequestBody CreateAppealRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.createAppeal(req.channelId(), req.messageId(), req.reason(), actor);
    }

    @PostMapping("/chat/appeals/{appealId}/resolve")
    public ChatAppealView resolveAppeal(
            @PathVariable UUID appealId,
            @RequestBody ResolveRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.resolveAppeal(appealId, req.decision(), req.note(), actor);
    }

    @PostMapping("/chat/messages/{messageId}/report")
    public ChatReportView reportMessage(
            @PathVariable String messageId,
            @RequestBody ReportMessageRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.reportMessage(req.channelId(), messageId, req.reason(), actor);
    }

    @PostMapping("/chat/reports/{reportId}/resolve")
    public ChatReportView resolveReport(
            @PathVariable UUID reportId,
            @RequestBody ResolveRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.resolveReport(reportId, req.decision(), req.note(), actor);
    }

    @GetMapping("/courses/{courseId}/chat/moderation-queue")
    public ModerationQueueView getModerationQueue(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return chatService.getModerationQueue(courseId, actor);
    }

    public record WsTicketResponse(String ticket, Instant expiresAt) {
    }

    public record OpenDmRequest(UUID targetUserId, String targetRole) {
    }

    public record SendMessageRequest(
            String content,
            String replyToMessageId,
            String quoteText,
            List<Object> attachments
    ) {
    }

    public record CreateAppealRequest(UUID channelId, String messageId, String reason) {
    }

    public record ReportMessageRequest(UUID channelId, String reason) {
    }

    public record ResolveRequest(String decision, String note) {
    }
}
