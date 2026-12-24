package com.codepath.gamification;

import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.StudentCourseEquipmentRepository;
import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class AuctionConcurrencyAndWsIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Autowired
    private CourseStudentWalletRepository walletRepository;

    @Autowired
    private StudentCourseEquipmentRepository equipmentRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    @SuppressWarnings("unchecked")
    void enforcesAtomicBidHoldsOutbidReleaseCancelRefundAndConcurrentSafety() throws Exception {
        UUID courseId = UUID.randomUUID();
        UUID profId = UUID.randomUUID();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();

        walletLedgerService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Subastas F6.1",
                "status", "ACTIVE"
        )));
        for (UUID sid : List.of(s1, s2)) {
            walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", sid.toString(),
                    "legajo", "70" + sid.toString().substring(0, 4),
                    "email", sid.toString().substring(0, 6) + "@codepath.edu.ar"
            )));
            CourseStudentWalletEntity w = walletRepository.findByCourseIdAndStudentUserId(courseId, sid).orElseThrow();
            ReflectionTestUtils.setField(w, "availableCoins", 1000);
            walletRepository.saveAndFlush(w);
        }

        // 1. WS ticket efimero en Redis
        ResponseEntity<Map> ticketResp = restTemplate.exchange(
                "/api/v1/gamification/auctions/ws-ticket",
                HttpMethod.POST,
                new HttpEntity<>(headers(s1, "ALUMNO")),
                Map.class
        );
        assertThat(ticketResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String ticket = (String) ticketResp.getBody().get("ticket");
        assertThat(redisTemplate.opsForValue().get("ws:ticket:" + ticket)).contains(s1.toString());

        // 2. Crear subasta de escudo
        ResponseEntity<Map> created = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "itemType", "LIFE_SHIELD",
                        "title", "Escudo dorado",
                        "minBidCoins", 200,
                        "durationMinutes", 30
                ), headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        String auctionId = (String) created.getBody().get("id");

        // 3. s1 puja 300 -> bloquea 300
        ResponseEntity<Map> b1 = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions/" + auctionId + "/bids",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("amountCoins", 300), headers(s1, "ALUMNO")),
                Map.class
        );
        assertThat(b1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(walletRepository.findByCourseIdAndStudentUserId(courseId, s1).orElseThrow().getAvailableCoins()).isEqualTo(700);
        assertThat(walletRepository.findByCourseIdAndStudentUserId(courseId, s1).orElseThrow().getBlockedCoins()).isEqualTo(300);

        // 4. Rechazo de bajada/retiro de puja -> 409 BID_MUST_EXCEED_CURRENT
        ResponseEntity<Map> lower = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions/" + auctionId + "/bids",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("amountCoins", 250), headers(s2, "ALUMNO")),
                Map.class
        );
        assertThat(lower.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(lower.getBody()).containsEntry("error", "BID_MUST_EXCEED_CURRENT");

        // 5. Dos pujas concurrentes iguales (500): solo una gana, cero saldos negativos
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<HttpStatus> bidS1 = () -> (HttpStatus) restTemplate.exchange(
                    "/api/v1/gamification/courses/" + courseId + "/auctions/" + auctionId + "/bids",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("amountCoins", 500), headers(s1, "ALUMNO")),
                    Map.class
            ).getStatusCode();
            Callable<HttpStatus> bidS2 = () -> (HttpStatus) restTemplate.exchange(
                    "/api/v1/gamification/courses/" + courseId + "/auctions/" + auctionId + "/bids",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("amountCoins", 500), headers(s2, "ALUMNO")),
                    Map.class
            ).getStatusCode();
            List<Future<HttpStatus>> results = pool.invokeAll(List.of(bidS1, bidS2));
            List<HttpStatus> statuses = List.of(results.get(0).get(), results.get(1).get());
            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
        }

        // 6. Cierre captura ganador y entrega LIFE_SHIELD; perdedor tiene 1000 disponibles y 0 bloqueados
        ResponseEntity<Map> closed = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions/" + auctionId + "/close",
                HttpMethod.POST,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(closed.getStatusCode()).isEqualTo(HttpStatus.OK);
        UUID winner = UUID.fromString((String) closed.getBody().get("winnerUserId"));
        UUID loser = winner.equals(s1) ? s2 : s1;

        CourseStudentWalletEntity winW = walletRepository.findByCourseIdAndStudentUserId(courseId, winner).orElseThrow();
        CourseStudentWalletEntity loseW = walletRepository.findByCourseIdAndStudentUserId(courseId, loser).orElseThrow();
        assertThat(winW.getAvailableCoins()).isEqualTo(500);
        assertThat(winW.getBlockedCoins()).isZero();
        assertThat(loseW.getAvailableCoins()).isEqualTo(1000);
        assertThat(loseW.getBlockedCoins()).isZero();
        assertThat(equipmentRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, winner)).hasSize(1);

        // 7. Cancelacion devuelve 100% del saldo bloqueado
        ResponseEntity<Map> auc2 = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "itemType", "EXTRA_LIFE",
                        "title", "Vida extra cancelable",
                        "minBidCoins", 100,
                        "durationMinutes", 30
                ), headers(profId, "PROFESOR")),
                Map.class
        );
        String auc2Id = (String) auc2.getBody().get("id");
        restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions/" + auc2Id + "/bids",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("amountCoins", 200), headers(loser, "ALUMNO")),
                Map.class
        );
        ResponseEntity<Map> cancelled = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/auctions/" + auc2Id + "/cancel",
                HttpMethod.POST,
                new HttpEntity<>(headers(profId, "PROFESOR")),
                Map.class
        );
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody()).containsEntry("status", "CANCELLED");
        CourseStudentWalletEntity loserAfterCancel = walletRepository.findByCourseIdAndStudentUserId(courseId, loser).orElseThrow();
        assertThat(loserAfterCancel.getAvailableCoins()).isEqualTo(1000);
        assertThat(loserAfterCancel.getBlockedCoins()).isZero();
    }

    private EventEnvelope envelope(String type, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), type, "1.0", Instant.now(), UUID.randomUUID().toString(), "test", payload);
    }

    private HttpHeaders headers(UUID userId, String role) {
        HttpHeaders h = new HttpHeaders();
        h.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        h.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        h.set(GatewayAuthFilter.HEADER_USER_ROLE, role);
        return h;
    }
}
