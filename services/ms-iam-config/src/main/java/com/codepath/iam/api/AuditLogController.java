package com.codepath.iam.api;

import com.codepath.iam.domain.model.AuditLogEntity;
import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.repository.AuditLogRepository;
import com.codepath.iam.domain.service.DomainException;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Consulta paginada del log inmutable de auditoria (exclusivo ADMIN).
 */
@RestController
@RequestMapping("/api/v1/iam/admin/audit-logs")
public class AuditLogController {

    private final AuditLogRepository auditLogRepository;

    public AuditLogController(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping
    public AuditLogPageView listAuditLogs(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Operacion restringida exclusivamente al rol ADMIN.");
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        PageRequest pageable = PageRequest.of(safePage, safeSize);

        Page<AuditLogEntity> result = StringUtils.hasText(action)
                ? auditLogRepository.findByActionOrderByCreatedAtDesc(action.trim(), pageable)
                : auditLogRepository.findAllByOrderByCreatedAtDesc(pageable);

        List<AuditLogItemView> items = result.getContent().stream()
                .map(AuditLogItemView::from)
                .toList();

        return new AuditLogPageView(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    public record AuditLogPageView(
            List<AuditLogItemView> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
    }

    public record AuditLogItemView(
            UUID id,
            UUID actorUserId,
            String actorRole,
            String action,
            String targetType,
            String targetId,
            String correlationId,
            Map<String, Object> details,
            Instant createdAt
    ) {
        public static AuditLogItemView from(AuditLogEntity entity) {
            return new AuditLogItemView(
                    entity.getId(),
                    entity.getActorUserId(),
                    entity.getActorRole(),
                    entity.getAction(),
                    entity.getTargetType(),
                    entity.getTargetId(),
                    entity.getCorrelationId(),
                    entity.getDetails(),
                    entity.getCreatedAt()
            );
        }
    }
}
