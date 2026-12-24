package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseAuctionEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseAuctionRepository extends JpaRepository<CourseAuctionEntity, UUID> {

    List<CourseAuctionEntity> findByCourseIdOrderByCreatedAtDesc(UUID courseId);

    List<CourseAuctionEntity> findByStatusAndEndsAtBefore(String status, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM CourseAuctionEntity a WHERE a.id = :id AND a.courseId = :courseId")
    Optional<CourseAuctionEntity> findByIdAndCourseIdForUpdate(
            @Param("id") UUID id,
            @Param("courseId") UUID courseId
    );
}
