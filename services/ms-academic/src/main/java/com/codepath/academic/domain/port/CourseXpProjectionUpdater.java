package com.codepath.academic.domain.port;

import com.codepath.academic.domain.model.ChallengeDifficulty;

import java.util.UUID;

/**
 * Puerto de actualizacion temporal de cache XP local.
 * En produccion/F2+ es no-op (ms-gamification es fuente de verdad); solo dev-f1-stub actualiza XP local para demo F1.
 */
public interface CourseXpProjectionUpdater {

    void onChallengeCompleted(UUID courseId, UUID studentUserId, ChallengeDifficulty difficulty);
}
