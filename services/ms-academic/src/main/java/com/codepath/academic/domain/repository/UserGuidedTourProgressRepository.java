package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.UserGuidedTourProgressEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserGuidedTourProgressRepository extends JpaRepository<UserGuidedTourProgressEntity, UUID> {
}
