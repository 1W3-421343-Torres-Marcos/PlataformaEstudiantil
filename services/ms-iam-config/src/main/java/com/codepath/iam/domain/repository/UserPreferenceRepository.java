package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.UserPreferenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserPreferenceRepository extends JpaRepository<UserPreferenceEntity, UUID> {
}
