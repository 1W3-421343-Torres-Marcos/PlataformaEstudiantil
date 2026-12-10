package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.RosterAuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RosterAuditLogRepository extends JpaRepository<RosterAuditLogEntity, UUID> {

    List<RosterAuditLogEntity> findByActionOrderByCreatedAtDesc(String action);

    List<RosterAuditLogEntity> findByCourseIdOrderByCreatedAtDesc(UUID courseId);
}
