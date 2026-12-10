package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CourseGamificationConfigRepository extends JpaRepository<CourseGamificationConfigEntity, UUID> {
}
