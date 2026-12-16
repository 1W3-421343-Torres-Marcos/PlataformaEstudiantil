package com.codepath.engagement.domain.repository;

import com.codepath.engagement.domain.model.EmailDeliveryLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EmailDeliveryLogRepository extends JpaRepository<EmailDeliveryLogEntity, UUID> {

    boolean existsByEventId(UUID eventId);
}
