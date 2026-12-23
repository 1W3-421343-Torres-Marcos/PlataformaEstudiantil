package com.codepath.gamification;

import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.messaging.EventEnvelope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GuidedTourRewardIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Test
    void creditsGuidedTourRewardIdempotentlyAndIsolatedByCourse() {
        UUID courseA = UUID.randomUUID();
        UUID courseB = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        EventEnvelope evt = new EventEnvelope(
                eventId,
                "guided_tour.completed",
                "1.0",
                Instant.now(),
                UUID.randomUUID().toString(),
                "ms-academic",
                Map.of(
                        "course_id", courseA.toString(),
                        "user_id", studentId.toString(),
                        "reward_xp", 50,
                        "reward_coins", 300,
                        "badge_code", "ONBOARDING_PIONEER"
                )
        );

        assertThat(walletLedgerService.handleEvent(evt)).isTrue();
        assertThat(walletLedgerService.handleEvent(evt)).isFalse();

        // Incluso con otro eventId, no duplica GUIDED_TOUR_REWARD en el mismo curso
        EventEnvelope dupLogical = new EventEnvelope(
                UUID.randomUUID(),
                "guided_tour.completed",
                "1.0",
                Instant.now(),
                UUID.randomUUID().toString(),
                "ms-academic",
                Map.of(
                        "course_id", courseA.toString(),
                        "user_id", studentId.toString(),
                        "reward_xp", 50,
                        "reward_coins", 300
                )
        );
        walletLedgerService.handleEvent(dupLogical);

        var actor = new com.codepath.gamification.security.AuthenticatedUser(
                studentId, com.codepath.gamification.security.Role.ALUMNO, "a@codepath.edu.ar", "5101", "corr");
        var walletA = walletLedgerService.getWallet(courseA, studentId, actor);
        assertThat(walletA.totalXp()).isEqualTo(50);
        assertThat(walletA.availableCoins()).isEqualTo(300);

        // Curso B permanece aislado sin recompensa
        EventEnvelope enrollB = new EventEnvelope(
                UUID.randomUUID(),
                "course.enrollment.validated",
                "1.0",
                Instant.now(),
                UUID.randomUUID().toString(),
                "ms-academic",
                Map.of("course_id", courseB.toString(), "user_id", studentId.toString(), "legajo", "5101", "email", "a@codepath.edu.ar")
        );
        walletLedgerService.handleEvent(enrollB);
        var walletB = walletLedgerService.getWallet(courseB, studentId, actor);
        assertThat(walletB.totalXp()).isEqualTo(0);
        assertThat(walletB.availableCoins()).isEqualTo(0);
    }
}
