package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.TermsAcceptanceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TermsAcceptanceRepository extends JpaRepository<TermsAcceptanceEntity, UUID> {

    List<TermsAcceptanceEntity> findByUserIdOrderByAcceptedAtDesc(UUID userId);
}
