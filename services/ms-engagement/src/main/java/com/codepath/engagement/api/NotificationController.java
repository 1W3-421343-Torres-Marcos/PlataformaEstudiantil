package com.codepath.engagement.api;

import com.codepath.engagement.domain.service.NotificationService;
import com.codepath.engagement.domain.service.NotificationService.MarkAllReadView;
import com.codepath.engagement.domain.service.NotificationService.NotificationListView;
import com.codepath.engagement.domain.service.NotificationService.NotificationTemplateView;
import com.codepath.engagement.domain.service.NotificationService.NotificationView;
import com.codepath.engagement.domain.service.NotificationService.StreamTicketView;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/engagement")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @PostMapping("/notifications/stream-ticket")
    public StreamTicketView issueStreamTicket(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return notificationService.issueStreamTicket(actor);
    }

    @GetMapping(value = "/notifications/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamNotifications(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl("no-cache, no-transform");
        headers.set("X-Accel-Buffering", "no");
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(notificationService.openStream(actor));
    }

    @GetMapping("/notifications")
    public NotificationListView listNotifications(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @RequestParam(defaultValue = "30") int limit
    ) {
        return notificationService.listMyNotifications(actor, limit);
    }

    @PatchMapping("/notifications/{notificationId}/read")
    public NotificationView markNotificationRead(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID notificationId
    ) {
        return notificationService.markAsRead(notificationId, actor);
    }

    @PostMapping("/notifications/read-all")
    public MarkAllReadView markAllRead(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return notificationService.markAllRead(actor);
    }

    @GetMapping("/courses/{courseId}/notification-templates")
    public List<NotificationTemplateView> listCourseTemplates(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return notificationService.listCourseTemplates(courseId, actor);
    }

    @PutMapping("/courses/{courseId}/notification-templates/{eventType}")
    public NotificationTemplateView updateCourseTemplate(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable String eventType,
            @Valid @RequestBody UpdateTemplateRequest request
    ) {
        boolean enabled = request.enabled() == null || request.enabled();
        return notificationService.upsertCourseTemplate(
                courseId,
                eventType,
                request.titleTemplate(),
                request.bodyTemplate(),
                enabled,
                actor
        );
    }

    public record UpdateTemplateRequest(
            @NotBlank @Size(max = 255) String titleTemplate,
            @NotBlank @Size(max = 4000) String bodyTemplate,
            Boolean enabled
    ) {
    }
}
