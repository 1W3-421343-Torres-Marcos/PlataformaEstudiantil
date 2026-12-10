package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.RoadmapSectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoadmapSectionRepository extends JpaRepository<RoadmapSectionEntity, UUID> {

    List<RoadmapSectionEntity> findByCourseIdAndActiveTrueOrderByOrderIndexAsc(UUID courseId);

    Optional<RoadmapSectionEntity> findByIdAndCourseIdAndActiveTrue(UUID id, UUID courseId);

    boolean existsByCourseIdAndOrderIndexAndActiveTrue(UUID courseId, int orderIndex);
}
