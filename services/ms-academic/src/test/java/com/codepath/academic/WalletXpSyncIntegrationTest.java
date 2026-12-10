package com.codepath.academic;

import com.codepath.academic.domain.model.CourseEntity;
import com.codepath.academic.domain.model.StudentCourseXpEntity;
import com.codepath.academic.domain.repository.CourseRepository;
import com.codepath.academic.domain.repository.StudentCourseXpRepository;
import com.codepath.academic.messaging.AcademicEventPublisher;
import com.codepath.academic.messaging.EventEnvelope;
import com.codepath.academic.messaging.WalletXpUpdatedHandler;
import com.codepath.academic.security.GatewayAuthFilter;
import com.codepath.academic.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class WalletXpSyncIntegrationTest extends AbstractAcademicIntegrationTest {

    @Autowired
    private WalletXpUpdatedHandler walletXpUpdatedHandler;

    @Autowired
    private StudentCourseXpRepository xpRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void updatesXpCacheIdempotentlyRespectingWalletVersionAndSupportsAdminResync() {
        UUID courseId = UUID.randomUUID();
        UUID profId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        courseRepository.save(CourseEntity.createDraft(
                courseId, "F2-SYNC", "Curso Sync", null, null, profId, "SYNC1234", Instant.now()));

        // Version 2 aplicada
        assertThat(walletXpUpdatedHandler.handleEvent(new EventEnvelope(
                UUID.randomUUID(),
                "wallet.xp.updated",
                "1.0",
                Instant.now(),
                "cid-1",
                "ms-gamification",
                Map.of(
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "total_xp", 250,
                        "wallet_version", 2
                )
        ))).isTrue();

        // Version 1 fuera de orden ignorada
        assertThat(walletXpUpdatedHandler.handleEvent(new EventEnvelope(
                UUID.randomUUID(),
                "wallet.xp.updated",
                "1.0",
                Instant.now(),
                "cid-2",
                "ms-gamification",
                Map.of(
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "total_xp", 100,
                        "wallet_version", 1
                )
        ))).isFalse();

        StudentCourseXpEntity cached = xpRepository
                .findById(new StudentCourseXpEntity.StudentCourseXpId(courseId, studentId))
                .orElseThrow();
        assertThat(cached.getTotalXp()).isEqualTo(250);
        assertThat(cached.getWalletVersion()).isEqualTo(2L);

        // Endpoint ADMIN resync-gamification emite course.created y course.roadmap.mandatory_updated
        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        adminHeaders.set(GatewayAuthFilter.HEADER_USER_ID, UUID.randomUUID().toString());
        adminHeaders.set(GatewayAuthFilter.HEADER_USER_ROLE, Role.ADMIN.name());

        ResponseEntity<Map> resyncResp = restTemplate.postForEntity(
                "/api/v1/academic/admin/courses/" + courseId + "/resync-gamification",
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(resyncResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_COURSE_CREATED),
                any(EventEnvelope.class)
        );
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(AcademicEventPublisher.ROUTING_ROADMAP_MANDATORY_UPDATED),
                any(EventEnvelope.class)
        );
    }
}
