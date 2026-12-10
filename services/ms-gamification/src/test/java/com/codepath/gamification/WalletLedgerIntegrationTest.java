package com.codepath.gamification;

import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.WalletLedgerRepository;
import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

class WalletLedgerIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Autowired
    private CourseStudentWalletRepository walletRepository;

    @Autowired
    private WalletLedgerRepository ledgerRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ParameterCacheReader parameterCacheReader;

    @BeforeEach
    void setUp() {
        reset(rabbitTemplate);
        redisTemplate.delete(List.of(
                ParameterCacheReader.CACHE_KEY_ALL,
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-01",
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-02",
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-03",
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-04",
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-09",
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-12"
        ));
    }

    @Test
    void readsParAllAndSingleKeysMatchingMsIamFormat() {
        redisTemplate.opsForValue().set(ParameterCacheReader.CACHE_KEY_ALL, """
                [
                  {"code":"PAR-04","value":20},
                  {"code":"PAR-09","value":[0,100,300,600,1000,1500,2100,2800,3600,4500]}
                ]
                """);
        assertThat(parameterCacheReader.getPar04VariationPercent()).isEqualTo(20);
        assertThat(parameterCacheReader.getPar09LevelThresholds()).hasSize(10).startsWith(0, 100, 300);

        parameterCacheReader.putParameterValue("PAR-04", "15");
        assertThat(parameterCacheReader.getPar04VariationPercent()).isEqualTo(15);
    }

    @Test
    void enforcesIdempotencyAntiFarmingPar04VariationCourseIsolationAndOutOfOrder() {
        UUID profId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID otherStudentId = UUID.randomUUID();
        UUID courseA = UUID.randomUUID();
        UUID courseB = UUID.randomUUID();

        // Curso A con alta normal
        walletLedgerService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseA.toString(),
                "professor_id", profId.toString(),
                "title", "Algoritmos A",
                "status", "ACTIVE"
        )));
        walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseA.toString(),
                "user_id", studentId.toString(),
                "legajo", "42101",
                "email", "alu1@universidad.edu"
        )));

        // Desafio 1: intento 1 => BASICO (100) + 15% = 115 XP, OBLIGATORIO = 100 monedas
        UUID ch1 = UUID.randomUUID();
        EventEnvelope completed1 = envelope("challenge.completed", Map.of(
                "course_id", courseA.toString(),
                "user_id", studentId.toString(),
                "challenge_id", ch1.toString(),
                "difficulty", "BASICO",
                "mandatory", true,
                "is_llm_generated", false,
                "attempt_number", 1,
                "max_retries", 3
        ));
        assertThat(walletLedgerService.handleEvent(completed1)).isTrue();
        // Reenvio duplicado del mismo event_id -> ignorado
        assertThat(walletLedgerService.handleEvent(completed1)).isFalse();

        // Anti-farming: segundo evento distinto para el mismo challenge_id -> no suma XP/monedas
        assertThat(walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseA.toString(),
                "user_id", studentId.toString(),
                "challenge_id", ch1.toString(),
                "difficulty", "BASICO",
                "mandatory", true,
                "is_llm_generated", false,
                "attempt_number", 1,
                "max_retries", 3
        )))).isTrue();

        // Desafio 2: intento 2 <= max_retries(3) => 0% => BASICO (100) XP, OPCIONAL = 50 monedas
        UUID ch2 = UUID.randomUUID();
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseA.toString(),
                "user_id", studentId.toString(),
                "challenge_id", ch2.toString(),
                "difficulty", "BASICO",
                "mandatory", false,
                "is_llm_generated", false,
                "attempt_number", 2,
                "max_retries", 3
        )));

        // Desafio 3: intento 4 > max_retries(3) => -15% => BASICO (85) XP, OBLIGATORIO = 100 monedas
        UUID ch3 = UUID.randomUUID();
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseA.toString(),
                "user_id", studentId.toString(),
                "challenge_id", ch3.toString(),
                "difficulty", "BASICO",
                "mandatory", true,
                "is_llm_generated", false,
                "attempt_number", 4,
                "max_retries", 3
        )));

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(GamificationEventPublisher.ROUTING_WALLET_XP_UPDATED),
                any(EventEnvelope.class)
        );

        // Out-of-order en Curso B: challenge.completed llega antes de course.enrollment.exception_granted
        UUID chB = UUID.randomUUID();
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseB.toString(),
                "user_id", studentId.toString(),
                "challenge_id", chB.toString(),
                "difficulty", "MEDIO",
                "mandatory", false,
                "is_llm_generated", false,
                "attempt_number", 1,
                "max_retries", 2
        )));
        walletLedgerService.handleEvent(envelope("course.enrollment.exception_granted", Map.of(
                "course_id", courseB.toString(),
                "user_id", studentId.toString(),
                "granted_by", profId.toString(),
                "reason", "Autorizado",
                "legajo", "42101",
                "email", "alu1@universidad.edu"
        )));

        HttpHeaders studentHeaders = headers(studentId, "ALUMNO");

        // Curso A: 115 + 100 + 85 = 300 XP, 100 + 50 + 100 = 250 monedas
        ResponseEntity<Map> walletAResp = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseA + "/wallet",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(walletAResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(walletAResp.getBody())
                .containsEntry("totalXp", 300)
                .containsEntry("availableCoins", 250)
                .containsEntry("currentLives", 3)
                .containsEntry("legajo", "42101");

        // Curso B aislado: 250 + 15% = 288 XP, 50 monedas, legajo completado sin pisar XP
        ResponseEntity<Map> walletBResp = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseB + "/wallet",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(walletBResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(walletBResp.getBody())
                .containsEntry("totalXp", 288)
                .containsEntry("availableCoins", 50)
                .containsEntry("legajo", "42101");

        // Ledger Curso A tiene exactamente 3 asientos inmutables
        ResponseEntity<List> ledgerAResp = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseA + "/ledger",
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                List.class
        );
        assertThat(ledgerAResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ledgerAResp.getBody()).hasSize(3);

        // Alumno no puede leer billetera de otro alumno (403)
        ResponseEntity<Map> forbiddenOther = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseA + "/wallet?studentUserId=" + otherStudentId,
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(forbiddenOther.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void llmChallengeAwardsPar02XpWithZeroCoinsAndIgnoresPar04() {
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        parameterCacheReader.putParameterValue("PAR-04", "50");

        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "difficulty", "BASICO",
                "mandatory", true,
                "is_llm_generated", true,
                "attempt_number", 1,
                "max_retries", 3
        )));
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "difficulty", "MEDIO",
                "mandatory", false,
                "is_llm_generated", true,
                "attempt_number", 5,
                "max_retries", 2
        )));
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", studentId.toString(),
                "challenge_id", UUID.randomUUID().toString(),
                "difficulty", "AVANZADO",
                "mandatory", true,
                "is_llm_generated", true,
                "attempt_number", 1,
                "max_retries", 1
        )));

        // PAR-02 defaults: BASICO=10, MEDIO=20, AVANZADO=30 -> 60 XP, 0 monedas
        var wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(wallet.getTotalXp()).isEqualTo(60);
        assertThat(wallet.getAvailableCoins()).isZero();
        assertThat(wallet.getCompletedChallengesCount()).isEqualTo(3);

        var ledger = ledgerRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, studentId);
        assertThat(ledger).hasSize(3);
        assertThat(ledger).allSatisfy(entry -> {
            assertThat(entry.getEntryType()).isEqualTo("LLM_CHALLENGE_COMPLETED");
            assertThat(entry.getCoinsDelta()).isZero();
            assertThat(entry.getMetadataJson().path("par04VariationPct").asInt()).isZero();
        });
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

    private HttpHeaders headers(UUID userId, String role) {
        HttpHeaders h = new HttpHeaders();
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role);
        return h;
    }
}
