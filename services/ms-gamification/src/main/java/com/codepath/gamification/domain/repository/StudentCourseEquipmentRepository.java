package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.StudentCourseEquipmentEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentCourseEquipmentRepository extends JpaRepository<StudentCourseEquipmentEntity, UUID> {

    List<StudentCourseEquipmentEntity> findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(UUID courseId, UUID studentUserId);

    Optional<StudentCourseEquipmentEntity> findByIdAndCourseIdAndStudentUserId(UUID id, UUID courseId, UUID studentUserId);

    long countByCourseIdAndStudentUserIdAndEquipmentTypeAndStatus(
            UUID courseId, UUID studentUserId, String equipmentType, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT e FROM StudentCourseEquipmentEntity e
            WHERE e.courseId = :courseId
              AND e.studentUserId = :studentUserId
              AND e.equipmentType = 'LIFE_SHIELD'
              AND e.status = 'EQUIPPED'
            ORDER BY e.equippedAt ASC
            """)
    List<StudentCourseEquipmentEntity> findEquippedShieldsForUpdate(
            @Param("courseId") UUID courseId,
            @Param("studentUserId") UUID studentUserId
    );
}
