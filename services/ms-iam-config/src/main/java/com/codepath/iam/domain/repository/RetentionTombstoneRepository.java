package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.RetentionTombstoneEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RetentionTombstoneRepository extends JpaRepository<RetentionTombstoneEntity, UUID> {
}
