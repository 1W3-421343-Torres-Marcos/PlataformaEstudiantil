package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.SharedRoadmapTemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SharedRoadmapTemplateRepository extends JpaRepository<SharedRoadmapTemplateEntity, UUID> {

    List<SharedRoadmapTemplateEntity> findByActiveTrueOrderByCreatedAtDesc();

    List<SharedRoadmapTemplateEntity> findByStatusAndActiveTrueOrderByCreatedAtDesc(String status);

    Optional<SharedRoadmapTemplateEntity> findByIdAndActiveTrue(UUID id);
}
