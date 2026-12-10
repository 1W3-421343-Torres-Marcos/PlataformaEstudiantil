package com.codepath.academic.infrastructure.client;

import com.codepath.academic.domain.model.ChallengeDifficulty;
import com.codepath.academic.domain.port.CourseXpProjectionUpdater;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@Profile("!dev-f1-stub")
public class NoOpCourseXpProjectionUpdater implements CourseXpProjectionUpdater {

    @Override
    public void onChallengeCompleted(UUID courseId, UUID studentUserId, ChallengeDifficulty difficulty) {
        // Fuente de verdad de XP delegada a ms-gamification via evento RabbitMQ challenge.completed.
    }
}
