package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.ProfessorWhitelistEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfessorWhitelistRepository extends JpaRepository<ProfessorWhitelistEntity, UUID> {

    Optional<ProfessorWhitelistEntity> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndActiveTrue(String email);

    List<ProfessorWhitelistEntity> findByActiveTrueOrderByCreatedAtDesc();
}
