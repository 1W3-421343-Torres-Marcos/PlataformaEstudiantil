package com.codepath.gamification.api;

import com.codepath.gamification.domain.service.RankingService;
import com.codepath.gamification.domain.service.RankingService.P90BorderView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Endpoint interno para proyeccion de bordes P90 hacia ms-ai (PAR-10, RF-IA-16..18).
 */
@RestController
public class InternalRankingController {

    private final RankingService rankingService;

    public InternalRankingController(RankingService rankingService) {
        this.rankingService = rankingService;
    }

    @GetMapping("/internal/courses/{courseId}/p90-border-students")
    public P90BorderView getP90BorderStudents(@PathVariable UUID courseId) {
        return rankingService.getP90BorderStudentsInternal(courseId);
    }
}
