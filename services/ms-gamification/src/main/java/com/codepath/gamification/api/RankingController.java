package com.codepath.gamification.api;

import com.codepath.gamification.domain.service.LevelCalculatorService;
import com.codepath.gamification.domain.service.LevelCalculatorService.CourseLevelsView;
import com.codepath.gamification.domain.service.RankingService;
import com.codepath.gamification.domain.service.RankingService.CourseRankingView;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gamification/courses/{courseId}")
public class RankingController {

    private final LevelCalculatorService levelCalculatorService;
    private final RankingService rankingService;

    public RankingController(LevelCalculatorService levelCalculatorService, RankingService rankingService) {
        this.levelCalculatorService = levelCalculatorService;
        this.rankingService = rankingService;
    }

    @GetMapping("/levels")
    public CourseLevelsView getCourseLevels(@PathVariable UUID courseId) {
        return levelCalculatorService.getCourseLevels(courseId);
    }

    @PutMapping("/levels")
    public CourseLevelsView updateCourseLevels(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestBody UpdateLevelsRequest request
    ) {
        return levelCalculatorService.updateCourseLevels(
                courseId,
                request != null ? request.thresholds() : null,
                actor
        );
    }

    @GetMapping("/ranking")
    public CourseRankingView getCourseRanking(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return rankingService.getCourseRanking(courseId, actor);
    }

    public record UpdateLevelsRequest(List<Integer> thresholds) {
    }
}
