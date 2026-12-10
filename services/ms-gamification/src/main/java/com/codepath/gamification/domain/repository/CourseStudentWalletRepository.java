package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseStudentWalletRepository extends JpaRepository<CourseStudentWalletEntity, UUID> {

    Optional<CourseStudentWalletEntity> findByCourseIdAndStudentUserId(UUID courseId, UUID studentUserId);

    List<CourseStudentWalletEntity> findByCourseId(UUID courseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM CourseStudentWalletEntity w WHERE w.courseId = :courseId AND w.studentUserId = :studentUserId")
    Optional<CourseStudentWalletEntity> findByCourseIdAndStudentUserIdForUpdate(
            @Param("courseId") UUID courseId,
            @Param("studentUserId") UUID studentUserId
    );

    List<CourseStudentWalletEntity> findByStudentUserIdOrderByUpdatedAtDesc(UUID studentUserId);
}
