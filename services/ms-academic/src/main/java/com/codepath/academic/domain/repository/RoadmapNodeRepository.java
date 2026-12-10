package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.RoadmapNodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoadmapNodeRepository extends JpaRepository<RoadmapNodeEntity, UUID> {

    List<RoadmapNodeEntity> findBySectionIdAndActiveTrueOrderByOrderIndexAsc(UUID sectionId);

    List<RoadmapNodeEntity> findBySectionIdInAndActiveTrueOrderByOrderIndexAsc(List<UUID> sectionIds);

    Optional<RoadmapNodeEntity> findByIdAndSectionIdAndActiveTrue(UUID id, UUID sectionId);

    @Query("""
            SELECT DISTINCT n.challengeId
            FROM RoadmapNodeEntity n
            JOIN RoadmapSectionEntity s ON n.sectionId = s.id
            WHERE s.courseId = :courseId
              AND s.active = true
              AND n.active = true
              AND n.mandatory = true
              AND n.challengeId IS NOT NULL
            """)
    List<UUID> findActiveMandatoryChallengeIdsByCourseId(@Param("courseId") UUID courseId);
    @Query("""
            SELECT COUNT(n) > 0
            FROM RoadmapNodeEntity n
            JOIN RoadmapSectionEntity s ON n.sectionId = s.id
            WHERE s.courseId = :courseId
              AND s.active = true
              AND n.active = true
              AND n.challengeId = :challengeId
            """)
    boolean existsActiveChallengeInCourseRoadmap(
            @Param("courseId") UUID courseId,
            @Param("challengeId") UUID challengeId
    );
}
