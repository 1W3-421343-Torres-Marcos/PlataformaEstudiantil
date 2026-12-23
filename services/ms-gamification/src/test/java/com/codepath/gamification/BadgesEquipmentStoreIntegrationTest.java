package com.codepath.gamification;

import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.security.GatewayAuthFilter;
import com.codepath.gamification.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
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

class BadgesEquipmentStoreIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Test
    void handlesStorePurchasesCourseIsolationShieldLifeProtectionAndFeaturedBadges() {
        UUID courseA = UUID.randomUUID();
        UUID courseB = UUID.randomUUID();
        UUID profId = UUID.randomUUID();
        UUID stuId = UUID.randomUUID();
        HttpHeaders profH = headers(profId, Role.PROFESOR, "p@codepath.edu.ar", "P53");
        HttpHeaders stuH = headers(stuId, Role.ALUMNO, "a@codepath.edu.ar", "5301");

        // Setup course A & B ACTIVE + enrolments
        for (UUID c : List.of(courseA, courseB)) {
            walletLedgerService.handleEvent(new EventEnvelope(
                    UUID.randomUUID(), "course.created", "1.0", Instant.now(), "corr", "ms-academic",
                    Map.of("course_id", c.toString(), "professor_id", profId.toString(), "title", "C", "status", "ACTIVE")
            ));
            walletLedgerService.handleEvent(new EventEnvelope(
                    UUID.randomUUID(), "course.enrollment.validated", "1.0", Instant.now(), "corr", "ms-academic",
                    Map.of("course_id", c.toString(), "user_id", stuId.toString(), "legajo", "5301", "email", "a@codepath.edu.ar")
            ));
        }

        // Dar monedas en curso A (800 = 300 tour + 500 de 5 desafios)
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "guided_tour.completed", "1.0", Instant.now(), "corr", "ms-academic",
                Map.of("course_id", courseA.toString(), "user_id", stuId.toString(), "reward_xp", 50, "reward_coins", 300, "badge_code", "ONBOARDING_PIONEER")
        ));
        for (int i = 0; i < 5; i++) {
            walletLedgerService.handleEvent(new EventEnvelope(
                    UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "corr", "ms-academic",
                    Map.of("course_id", courseA.toString(), "user_id", stuId.toString(), "challenge_id", UUID.randomUUID().toString(),
                            "difficulty", "BASICO", "mandatory", true, "attempt_number", 1, "max_retries", 0)
            ));
        }

        // 1. Comprar vida con 3/3 -> 409 LIVES_ALREADY_AT_MAX
        ResponseEntity<Map> maxLivesResp = restTemplate.postForEntity(
                "/api/v1/gamification/courses/" + courseA + "/store/purchase",
                new HttpEntity<>(Map.of("itemType", "EXTRA_LIFE", "autoEquip", false), stuH),
                Map.class
        );
        assertThat(maxLivesResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(maxLivesResp.getBody().get("error")).isEqualTo("LIVES_ALREADY_AT_MAX");

        // 2. Comprar escudo en curso B (0 monedas) -> 409 INSUFFICIENT_COINS (aislamiento estricto)
        ResponseEntity<Map> noCoinsB = restTemplate.postForEntity(
                "/api/v1/gamification/courses/" + courseB + "/store/purchase",
                new HttpEntity<>(Map.of("itemType", "LIFE_SHIELD", "autoEquip", true), stuH),
                Map.class
        );
        assertThat(noCoinsB.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(noCoinsB.getBody().get("error")).isEqualTo("INSUFFICIENT_COINS");

        // 3. Comprar y auto-equipar LIFE_SHIELD en curso A (800 - 500 = 300)
        ResponseEntity<Map> buyShield = restTemplate.postForEntity(
                "/api/v1/gamification/courses/" + courseA + "/store/purchase",
                new HttpEntity<>(Map.of("itemType", "LIFE_SHIELD", "autoEquip", true), stuH),
                Map.class
        );
        assertThat(buyShield.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(buyShield.getBody().get("availableCoinsAfter")).isEqualTo(300);

        // 4. Fallo con life_lost=true en curso A -> escudo consumido, vidas intactas (3/3) e historico 0!
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.failed", "1.0", Instant.now(), "corr", "ms-academic",
                Map.of("course_id", courseA.toString(), "user_id", stuId.toString(), "challenge_id", UUID.randomUUID().toString(),
                        "attempt_number", 1, "max_retries", 0, "life_lost", true)
        ));
        var walletA = walletLedgerService.getWallet(courseA, stuId,
                new com.codepath.gamification.security.AuthenticatedUser(stuId, Role.ALUMNO, "a@codepath.edu.ar", "5301", "corr"));
        assertThat(walletA.currentLives()).isEqualTo(3);
        assertThat(walletA.historicalLivesLost()).isEqualTo(0);

        // 5. Fallo en curso B -> escudo de A NO protege B! Pierde vida en B
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.failed", "1.0", Instant.now(), "corr", "ms-academic",
                Map.of("course_id", courseB.toString(), "user_id", stuId.toString(), "challenge_id", UUID.randomUUID().toString(),
                        "attempt_number", 1, "max_retries", 0, "life_lost", true)
        ));
        var walletB = walletLedgerService.getWallet(courseB, stuId,
                new com.codepath.gamification.security.AuthenticatedUser(stuId, Role.ALUMNO, "a@codepath.edu.ar", "5301", "corr"));
        assertThat(walletB.currentLives()).isEqualTo(2);
        assertThat(walletB.historicalLivesLost()).isEqualTo(1);

        // 6. Segundo fallo en curso A (sin escudo) -> pierde vida (2/3) y compra vida por 300 -> 3/3 (historico sigue en 1!)
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.failed", "1.0", Instant.now(), "corr", "ms-academic",
                Map.of("course_id", courseA.toString(), "user_id", stuId.toString(), "challenge_id", UUID.randomUUID().toString(),
                        "attempt_number", 1, "max_retries", 0, "life_lost", true)
        ));
        ResponseEntity<Map> buyLife = restTemplate.postForEntity(
                "/api/v1/gamification/courses/" + courseA + "/store/purchase",
                new HttpEntity<>(Map.of("itemType", "EXTRA_LIFE", "autoEquip", false), stuH),
                Map.class
        );
        assertThat(buyLife.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(buyLife.getBody().get("currentLivesAfter")).isEqualTo(3);
        var walletAAfter = walletLedgerService.getWallet(courseA, stuId,
                new com.codepath.gamification.security.AuthenticatedUser(stuId, Role.ALUMNO, "a@codepath.edu.ar", "5301", "corr"));
        assertThat(walletAAfter.historicalLivesLost()).isEqualTo(1);

        // 7. Insignias automaticas + docente + tope 3 destacadas
        restTemplate.postForEntity(
                "/api/v1/gamification/courses/" + courseA + "/badges/award",
                new HttpEntity<>(Map.of("studentUserId", stuId.toString(), "badgeCode", "CLEAN_CODE_GUARDIAN"), profH),
                Map.class
        );
        ResponseEntity<List> badges = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseA + "/badges", HttpMethod.GET, new HttpEntity<>(stuH), List.class);
        assertThat(badges.getBody().size()).isGreaterThanOrEqualTo(4);

        for (String code : List.of("ONBOARDING_PIONEER", "FIRST_BLOOD_SOLVER", "STREAK_5_CHALLENGES")) {
            ResponseEntity<Map> f = restTemplate.exchange(
                    "/api/v1/gamification/courses/" + courseA + "/badges/" + code + "/featured",
                    HttpMethod.PUT, new HttpEntity<>(Map.of("featured", true), stuH), Map.class);
            assertThat(f.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        ResponseEntity<Map> fourth = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseA + "/badges/CLEAN_CODE_GUARDIAN/featured",
                HttpMethod.PUT, new HttpEntity<>(Map.of("featured", true), stuH), Map.class);
        assertThat(fourth.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    private HttpHeaders headers(UUID userId, Role role, String email, String legajo) {
        HttpHeaders h = new HttpHeaders();
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        h.set(GatewayAuthFilter.HEADER_USER_EMAIL, email);
        h.set(GatewayAuthFilter.HEADER_USER_LEGAJO, legajo);
        h.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return h;
    }
}
