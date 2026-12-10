package com.codepath.academic.infrastructure.client;

import com.codepath.academic.domain.model.ChallengeDifficulty;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.port.CourseXpProjectionUpdater;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

/**
 * Proyeccion local temporal exclusiva del perfil dev-f1-stub para demo F1 antes de implementar ms-gamification en F2.
 */
@Component
@Profile("dev-f1-stub")
public class DevF1CourseXpProjectionUpdater implements CourseXpProjectionUpdater {

    private final StudentCourseXpRepository xpRepository;
    private final Clock clock;

    public DevF1CourseXpProjectionUpdater(StudentCourseXpRepository xpRepository, Clock clock) {
        this.xpRepository = xpRepository;
        this.clock = clock;
    }

    @Override
    public void onChallengeCompleted(UUID courseId, UUID studentUserId, ChallengeDifficulty difficulty) {
        int delta = switch (difficulty) {
            case BASICO -> 100;
            case MEDIO -> 250;
            case AVANZADO -> 500;
        };
        StudentCourseXpEntity entity = xpRepository
                .findById(new StudentCourseXpEntity.StudentCourseXpId(courseId, studentUserId))
                .orElseGet(() -> StudentCourseXpEntity.create(courseId, studentUserId, 0, clock.instant()));
        entity.addXp(delta, clock.instant());
        xpRepository.save(entity);
    }
}
