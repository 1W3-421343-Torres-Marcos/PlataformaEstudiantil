package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.AllowedStudentDomainEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AllowedStudentDomainRepository extends JpaRepository<AllowedStudentDomainEntity, UUID> {

    Optional<AllowedStudentDomainEntity> findByDomainIgnoreCase(String domain);

    boolean existsByDomainIgnoreCaseAndActiveTrue(String domain);

    List<AllowedStudentDomainEntity> findByActiveTrueOrderByDomainAsc();
}
