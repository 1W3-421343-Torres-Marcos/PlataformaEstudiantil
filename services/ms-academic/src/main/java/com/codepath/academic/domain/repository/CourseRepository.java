package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseRepository extends JpaRepository<CourseEntity, UUID> {

    Optional<CourseEntity> findByInviteCodeIgnoreCaseAndActiveTrue(String inviteCode);

    List<CourseEntity> findByProfessorIdAndActiveTrueOrderByCreatedAtDesc(UUID professorId);

    boolean existsByInviteCodeIgnoreCase(String inviteCode);
}
