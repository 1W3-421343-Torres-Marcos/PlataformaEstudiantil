package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.RoadmapEdgeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RoadmapEdgeRepository extends JpaRepository<RoadmapEdgeEntity, UUID> {

    List<RoadmapEdgeEntity> findByCourseIdAndActiveTrue(UUID courseId);
}
