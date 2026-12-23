package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.BadgeDefinitionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BadgeDefinitionRepository extends JpaRepository<BadgeDefinitionEntity, String> {

    List<BadgeDefinitionEntity> findByActiveTrueOrderByCodeAsc();
}
