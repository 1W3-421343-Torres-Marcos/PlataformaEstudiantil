package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.AuditLogEntity;
import com.codepath.iam.domain.repository.AuditLogRepository;
import com.codepath.iam.security.GatewayAuthFilter;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Registra eventos inmutables de auditoria en db_iam (RF-ROL-06, RF-NFR-10).
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInCurrentTransaction(
            UUID actorUserId,
            String actorRole,
            String action,
            String targetType,
            String targetId,
            Map<String, Object> details
    ) {
        auditLogRepository.save(AuditLogEntity.of(
                actorUserId,
                actorRole,
                action,
                targetType,
                targetId,
                MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID),
                details
        ));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependent(
            UUID actorUserId,
            String actorRole,
            String action,
            String targetType,
            String targetId,
            Map<String, Object> details
    ) {
        auditLogRepository.save(AuditLogEntity.of(
                actorUserId,
                actorRole,
                action,
                targetType,
                targetId,
                MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID),
                details
        ));
    }
}
