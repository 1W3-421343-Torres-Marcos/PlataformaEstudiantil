package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.RoadmapNodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoadmapNodeRepository extends JpaRepository<RoadmapNodeEntity, UUID> {

    List<RoadmapNodeEntity> findBySectionIdAndActiveTrueOrderByOrderIndexAsc(UUID sectionId);

    List<RoadmapNodeEntity> findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(List<UUID> sectionIds);

    Optional<RoadmapNodeEntity> findByIdAndSectionIdAndActiveTrue(UUID id, UUID sectionId);
}
