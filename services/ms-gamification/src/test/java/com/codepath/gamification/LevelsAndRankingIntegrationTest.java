package com.codepath.gamification;

import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

class LevelsAndRankingIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Autowired
    private CourseStudentWalletRepository walletRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void setUp() {
        reset(rabbitTemplate);
        redisTemplate.delete(List.of(
                ParameterCacheReader.CACHE_KEY_ALL,
                ParameterCacheReader.CACHE_KEY_PREFIX + "PAR-09"
        ));
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesLevelsValidationPercentileThresholdCascadeTieBreakersAndMasking() {
        UUID profId = UUID.randomUUID();
        UUID otherProfId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        UUID mandatoryChallengeId = UUID.randomUUID();
        UUID optionalChallengeId = UUID.randomUUID();

        walletLedgerService.handleEvent(envelope("course.created", Map.of(
                "course_id", courseId.toString(),
                "professor_id", profId.toString(),
                "title", "Estructuras F2.3",
                "status", "ACTIVE"
        )));

        // 1. N = 9 alumnos inicialmente -> percentilesActive = false, todos NEUTRAL, 0 ranking.zone.changed
        List<UUID> studentIds = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            UUID sid = UUID.randomUUID();
            studentIds.add(sid);
            walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", sid.toString(),
                    "legajo", String.format("50%02d", i + 1),
                    "email", "alu" + i + "@codepath.edu.ar"
            )));
            // XP descendente por indice inverso para tener posiciones iniciales claras
            int completions = (9 - i);
            for (int c = 0; c < completions; c++) {
                walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                        "course_id", courseId.toString(),
                        "user_id", sid.toString(),
                        "challenge_id", (c == 0 ? mandatoryChallengeId : UUID.randomUUID()).toString(),
                        "difficulty", "BASICO",
                        "mandatory", c == 0,
                        "is_llm_generated", false,
                        "attempt_number", 1,
                        "max_retries", 3
                )));
            }
        }

        verify(rabbitTemplate, never()).convertAndSend(
                eq("codepath.events"),
                eq(GamificationEventPublisher.ROUTING_RANKING_ZONE_CHANGED),
                any(EventEnvelope.class)
        );

        HttpHeaders profHeaders = headers(profId, "PROFESOR");
        ResponseEntity<Map> rank9 = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/ranking",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(rank9.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rank9.getBody())
                .containsEntry("totalStudents", 9)
                .containsEntry("percentilesActive", false)
                .containsEntry("cutSize", 0);
        List<Map<String, Object>> entries9 = (List<Map<String, Object>>) rank9.getBody().get("entries");
        assertThat(entries9).allSatisfy(e -> assertThat(e.get("zone")).isEqualTo("NEUTRAL"));

        // 2. Al inscribir alumno 10 -> percentilesActive=true (cutSize=1), emite ranking.zone.changed desde escritura
        UUID tenthId = UUID.randomUUID();
        studentIds.add(tenthId);
        walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                "course_id", courseId.toString(),
                "user_id", tenthId.toString(),
                "legajo", "5010",
                "email", "alu9@codepath.edu.ar"
        )));
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(GamificationEventPublisher.ROUTING_RANKING_ZONE_CHANGED),
                any(EventEnvelope.class)
        );

        // Limpiar mocks y confirmar que GET /ranking NO emite ranking.zone.changed
        reset(rabbitTemplate);
        ResponseEntity<Map> rank10 = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/ranking",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(rank10.getBody())
                .containsEntry("totalStudents", 10)
                .containsEntry("percentilesActive", true)
                .containsEntry("cutSize", 1)
                .containsEntry("totalMandatoryCount", 0);
        // Con totalMandatoryCount == 0 -> promotionCandidate DEBE ser false
        List<Map<String, Object>> entries10 = (List<Map<String, Object>>) rank10.getBody().get("entries");
        assertThat(entries10.get(0)).containsEntry("zone", "P90").containsEntry("promotionCandidate", false);
        assertThat(entries10.get(9)).containsEntry("zone", "P10");
        verify(rabbitTemplate, never()).convertAndSend(
                eq("codepath.events"),
                eq(GamificationEventPublisher.ROUTING_RANKING_ZONE_CHANGED),
                any(EventEnvelope.class)
        );

        // 3. Registrar 5 alumnos mas (N = 15 -> cutSize = ceil(15 * 0.10) = 2)
        // Armar desempates exactos con mismo XP para validar cascada (badges DESC -> historicalLivesLost ASC -> completed DESC)
        for (int i = 10; i < 15; i++) {
            UUID sid = UUID.randomUUID();
            studentIds.add(sid);
            walletLedgerService.handleEvent(envelope("course.enrollment.validated", Map.of(
                    "course_id", courseId.toString(),
                    "user_id", sid.toString(),
                    "legajo", String.format("50%02d", i + 1),
                    "email", "alu" + i + "@codepath.edu.ar"
            )));
        }

        // Configurar desempate en alumnos 10 y 11 con exactamente mismo XP = 500
        UUID tieHighBadge = studentIds.get(10);
        UUID tieZeroLivesLost = studentIds.get(11);
        UUID tieWithLifeLost = studentIds.get(12);
        for (UUID sid : List.of(tieHighBadge, tieZeroLivesLost, tieWithLifeLost)) {
            CourseStudentWalletEntity w = walletRepository.findByCourseIdAndStudentUserId(courseId, sid).orElseThrow();
            ReflectionTestUtils.setField(w, "totalXp", 5000);
            walletRepository.saveAndFlush(w);
        }
        // tieHighBadge tiene 2 badges + 0 vidas perdidas; tieZeroLivesLost tiene 1 badge + 0 vidas perdidas; tieWithLifeLost tiene 1 badge + 1 vida perdida
        setBadgesAndLivesLost(courseId, tieHighBadge, 2, 0);
        setBadgesAndLivesLost(courseId, tieZeroLivesLost, 1, 0);
        setBadgesAndLivesLost(courseId, tieWithLifeLost, 1, 1);

        // Alumno 10 (tieHighBadge) completa obligatorio; tieZeroLivesLost solo completa opcional; tieWithLifeLost completa obligatorio pero tiene 1 vida perdida
        walletLedgerService.handleEvent(envelope("course.roadmap.mandatory_updated", Map.of(
                "course_id", courseId.toString(),
                "mandatory_challenge_ids", List.of(mandatoryChallengeId.toString())
        )));
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", tieHighBadge.toString(),
                "challenge_id", mandatoryChallengeId.toString(),
                "difficulty", "BASICO",
                "mandatory", true,
                "is_llm_generated", false,
                "attempt_number", 1,
                "max_retries", 3
        )));
        walletLedgerService.handleEvent(envelope("challenge.completed", Map.of(
                "course_id", courseId.toString(),
                "user_id", tieWithLifeLost.toString(),
                "challenge_id", mandatoryChallengeId.toString(),
                "difficulty", "BASICO",
                "mandatory", true,
                "is_llm_generated", false,
                "attempt_number", 1,
                "max_retries", 3
        )));
        // Igualar XP y fijar badges exactos de los 3 despues del challenge para probar desempate puro por badges / historicalLivesLost
        for (UUID sid : List.of(tieHighBadge, tieZeroLivesLost, tieWithLifeLost)) {
            CourseStudentWalletEntity w = walletRepository.findByCourseIdAndStudentUserId(courseId, sid).orElseThrow();
            ReflectionTestUtils.setField(w, "totalXp", 5000);
            if (sid.equals(tieHighBadge)) {
                ReflectionTestUtils.setField(w, "badgesCount", 2);
            } else {
                ReflectionTestUtils.setField(w, "badgesCount", 1);
            }
            walletRepository.saveAndFlush(w);
        }

        // Vista docente sin enmascarar (N = 15, cutSize = 2)
        ResponseEntity<Map> rankProf15 = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/ranking",
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(rankProf15.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rankProf15.getBody())
                .containsEntry("totalStudents", 15)
                .containsEntry("cutSize", 2)
                .containsEntry("totalMandatoryCount", 1);

        List<Map<String, Object>> profEntries = (List<Map<String, Object>>) rankProf15.getBody().get("entries");
        // Posicion 1: tieHighBadge (2 badges, P90, 0 vidas perdidas, 1/1 obligatorios -> promotionCandidate = true)
        assertThat(profEntries.get(0))
                .containsEntry("studentUserId", tieHighBadge.toString())
                .containsEntry("zone", "P90")
                .containsEntry("promotionCandidate", true)
                .containsEntry("masked", false);
        // Posicion 2: tieZeroLivesLost (1 badge, 0 vidas perdidas -> gana desempate a tieWithLifeLost, pero 0/1 obligatorios -> promotionCandidate=false)
        assertThat(profEntries.get(1))
                .containsEntry("studentUserId", tieZeroLivesLost.toString())
                .containsEntry("zone", "P90")
                .containsEntry("promotionCandidate", false);
        // Posicion 3: tieWithLifeLost (1 vida perdida -> queda fuera de P90)
        assertThat(profEntries.get(2))
                .containsEntry("studentUserId", tieWithLifeLost.toString())
                .containsEntry("zone", "NEUTRAL")
                .containsEntry("promotionCandidate", false);
        // Bottom 2 son P10
        assertThat(profEntries.get(13)).containsEntry("zone", "P10");
        assertThat(profEntries.get(14)).containsEntry("zone", "P10");

        // Endpoint interno de bordes P90 para ms-ai (N=15, cutSize=2 -> posiciones 1..4)
        HttpHeaders internalHeaders = new HttpHeaders();
        internalHeaders.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        ResponseEntity<Map> borderResp = restTemplate.exchange(
                "/internal/courses/" + courseId + "/p90-border-students",
                HttpMethod.GET,
                new HttpEntity<>(internalHeaders),
                Map.class
        );
        assertThat(borderResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(borderResp.getBody())
                .containsEntry("totalStudents", 15)
                .containsEntry("cutSize", 2);
        List<String> borderIds = (List<String>) borderResp.getBody().get("borderStudentIds");
        assertThat(borderIds).containsExactly(
                (String) profEntries.get(0).get("studentUserId"),
                (String) profEntries.get(1).get("studentUserId"),
                (String) profEntries.get(2).get("studentUserId"),
                (String) profEntries.get(3).get("studentUserId")
        );

        // 4. Vista ALUMNO en posicion intermedia (pos 6): top 3 & bottom 3 muestran solo legajo; resto intermedio enmascarado; propia visible
        UUID middleStudentId = UUID.fromString((String) profEntries.get(5).get("studentUserId"));
        HttpHeaders middleStudentHeaders = headers(middleStudentId, "ALUMNO");
        ResponseEntity<Map> rankStudent15 = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/ranking",
                HttpMethod.GET,
                new HttpEntity<>(middleStudentHeaders),
                Map.class
        );
        assertThat(rankStudent15.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> studentEntries = (List<Map<String, Object>>) rankStudent15.getBody().get("entries");

        // Top 1..3: legajo visible, studentUserId null, email null, masked false
        for (int idx : List.of(0, 1, 2, 12, 13, 14)) {
            assertThat(studentEntries.get(idx).get("studentUserId")).isNull();
            assertThat(studentEntries.get(idx).get("email")).isNull();
            assertThat(studentEntries.get(idx).get("legajo")).isNotNull();
            assertThat(studentEntries.get(idx)).containsEntry("masked", false);
        }
        // Intermedio tercero (pos 5 -> index 4): totalmente enmascarado
        assertThat(studentEntries.get(4).get("studentUserId")).isNull();
        assertThat(studentEntries.get(4).get("legajo")).isNull();
        assertThat(studentEntries.get(4).get("email")).isNull();
        assertThat(studentEntries.get(4)).containsEntry("masked", true);
        // Propia (pos 6 -> index 5): visible completa
        assertThat(studentEntries.get(5))
                .containsEntry("studentUserId", middleStudentId.toString())
                .containsEntry("currentUser", true)
                .containsEntry("masked", false);
        assertThat(studentEntries.get(5).get("legajo")).isNotNull();

        // 5. Niveles cosmeticos: validacion 400/403, custom sin resetear XP y bloqueo 409 en ARCHIVED
        ResponseEntity<Map> invalidLevels = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/levels",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("thresholds", List.of(0, 100, 100)), profHeaders),
                Map.class
        );
        assertThat(invalidLevels.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<Map> forbiddenLevels = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/levels",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("thresholds", List.of(0, 500, 1500)), headers(otherProfId, "PROFESOR")),
                Map.class
        );
        assertThat(forbiddenLevels.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Map> customLevels = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/levels",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("thresholds", List.of(0, 1000, 3000, 6000)), profHeaders),
                Map.class
        );
        assertThat(customLevels.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(customLevels.getBody()).containsEntry("custom", true);

        // Con 5000 XP y curva [0, 1000, 3000, 6000], el nivel es 3 sin resetear totalXp (sigue en 5000)
        ResponseEntity<Map> walletAfterLevels = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/wallet?studentUserId=" + tieHighBadge,
                HttpMethod.GET,
                new HttpEntity<>(profHeaders),
                Map.class
        );
        assertThat(walletAfterLevels.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(walletAfterLevels.getBody())
                .containsEntry("totalXp", 5000)
                .containsEntry("level", 3)
                .containsEntry("maxLevel", 4);

        // Archivar curso -> PUT /levels responde 409 COURSE_ARCHIVED_READ_ONLY
        walletLedgerService.handleEvent(envelope("course.archived", Map.of(
                "course_id", courseId.toString(),
                "archived_at", Instant.now().toString()
        )));
        ResponseEntity<Map> archivedLevels = restTemplate.exchange(
                "/api/v1/gamification/courses/" + courseId + "/levels",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("thresholds", List.of(0, 100)), profHeaders),
                Map.class
        );
        assertThat(archivedLevels.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(archivedLevels.getBody()).containsEntry("error", "COURSE_ARCHIVED_READ_ONLY");
    }

    private void setBadgesAndLivesLost(UUID courseId, UUID studentId, int badges, int historicalLivesLost) {
        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        ReflectionTestUtils.setField(wallet, "badgesCount", badges);
        ReflectionTestUtils.setField(wallet, "historicalLivesLost", historicalLivesLost);
        walletRepository.saveAndFlush(wallet);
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
