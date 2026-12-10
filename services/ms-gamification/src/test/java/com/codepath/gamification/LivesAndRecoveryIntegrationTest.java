package com.codepath.gamification;

import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.WalletLedgerRepository;
import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class LivesAndRecoveryIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Autowired
    private CourseStudentWalletRepository walletRepository;

    @Autowired
    private WalletLedgerRepository ledgerRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void setUp() {
        reset(rabbitTemplate);
        redisTemplate.delete(List.of(
                ParameterCacheReader.CACHE_KEY_ALL,
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-12"
        ));
    }

    @Test
    void deductsLivesMonotonicallyAndRecoversStrictlyZeroToOne() {
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        // Intento fallido sin agotamiento de reintentos -> NO descuenta vida
        walletLedgerService.handleEvent(envelope("challenge.failed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "attempt_number", 1,
                "life_lost", false
        )));
        assertThat(walletRepository.findByCourseIdAndStudentUserId(courseId, studentId)).isEmpty();

        // Perdida de las 3 vidas iniciales (PAR-12 default = 3)
        for (int i = 1; i <= 3; i++) {
            walletLedgerService.handleEvent(envelope("challenge.failed", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", studentId.toString(),
                    "challenge_id", UUID.randomUUID().toString(),
                    "attempt_number", i + 2,
                    "life_lost", true
            )));
        }

        // Evento adicional cuando ya tiene 0 vidas -> no baja de 0 ni suma historical_lives_lost
        walletLedgerService.handleEvent(envelope("challenge.failed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "attempt_number", 6,
                "life_lost", true
        )));

        var zeroLivesWallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(zeroLivesWallet.getCurrentLives()).isZero();
        assertThat(zeroLivesWallet.getHistoricalLivesLost()).isEqualTo(3);
        assertThat(zeroLivesWallet.isRecoveryRequired()).isTrue();
        assertThat(zeroLivesWallet.getWalletVersion()).isEqualTo(3L);

        // Recuperacion estricta 0 -> 1 con 0 XP, 0 monedas y historical_lives_lost intacto (= 3)
        walletLedgerService.handleEvent(envelope("life_recovery.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "attempt_number", 2
        )));

        // Evento tardio/duplicado con otro event_id cuando ya tiene 1 vida -> no-op (nunca sube a 2)
        walletLedgerService.handleEvent(envelope("life_recovery.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "attempt_number", 3
        )));

        var recoveredWallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(recoveredWallet.getCurrentLives()).isEqualTo(1);
        assertThat(recoveredWallet.getHistoricalLivesLost()).isEqualTo(3);
        assertThat(recoveredWallet.isRecoveryRequired()).isFalse();
        assertThat(recoveredWallet.getTotalXp()).isZero();
        assertThat(recoveredWallet.getAvailableCoins()).isZero();
        assertThat(recoveredWallet.getWalletVersion()).isEqualTo(4L);

        var ledger = ledgerRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, studentId);
        assertThat(ledger).hasSize(4); // 3 LIFE_LOST + 1 LIFE_RECOVERED
        assertThat(ledger.get(0).getEntryType()).isEqualTo("LIFE_RECOVERED");
        assertThat(ledger.get(0).getXpDelta()).isZero();
        assertThat(ledger.get(0).getCoinsDelta()).isZero();

        // 3 wallet.lives.updated por caidas + 1 por recuperacion = 4 publicaciones
        verify(rabbitTemplate, times(4)).convertAndSend(
                eq("codepath.events"),
                eq(GamificationEventPublisher.ROUTING_WALLET_LIVES_UPDATED),
                any(EventEnvelope.class)
        );
    }

    private EventEnvelope envelope(String type, Map<String, Object> payload) {
        return new EventEnvelope(
                UUID.randomUUID(),
                type,
                "1.0",
                Instant.now(),
                UUID.randomUUID().toString(),
                "test",
                payload
        );
    }
}
