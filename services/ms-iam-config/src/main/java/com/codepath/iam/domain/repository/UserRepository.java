package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio exclusivo de usuarios en db_iam.
 */
public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.role = com.codepath.iam.domain.model.Role.ADMIN AND u.active = true AND u.status <> com.codepath.iam.domain.model.UserStatus.DEACTIVATED ORDER BY u.id")
    List<UserEntity> findActiveAdminsForUpdate();

    List<UserEntity> findByRoleAndActiveTrueOrderByCreatedAtAsc(Role role);

    long countByRoleAndActiveTrue(Role role);

    Optional<UserEntity> findByUsernameIgnoreCase(String username);

    Optional<UserEntity> findByEmailIgnoreCase(String email);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByLegajoIgnoreCase(String legajo);
}
