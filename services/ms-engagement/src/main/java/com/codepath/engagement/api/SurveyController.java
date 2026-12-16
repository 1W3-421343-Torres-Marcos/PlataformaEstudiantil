package com.codepath.engagement.api;

import com.codepath.engagement.domain.service.SurveyService;
import com.codepath.engagement.domain.service.SurveyService.CourseSurveyStatusView;
import com.codepath.engagement.domain.service.SurveyService.CreateSurveyPeriodCommand;
import com.codepath.engagement.domain.service.SurveyService.PendingSurveyView;
import com.codepath.engagement.domain.service.SurveyService.SubmitSurveyCommand;
import com.codepath.engagement.domain.service.SurveyService.SurveyCompletionView;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/engagement")
public class SurveyController {

    private final SurveyService surveyService;

    public SurveyController(SurveyService surveyService) {
        this.surveyService = surveyService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "ms-engagement");
    }

    @GetMapping("/surveys/pending")
    public List<PendingSurveyView> listPendingSurveys(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return surveyService.listPendingSurveys(actor);
    }

    @GetMapping("/courses/{courseId}/survey-status")
    public CourseSurveyStatusView getCourseSurveyStatus(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return surveyService.getCourseSurveyStatus(courseId, actor);
    }

    @PostMapping("/surveys/{surveyPeriodId}/submit")
    public SurveyCompletionView submitSurvey(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID surveyPeriodId,
            @RequestBody SubmitSurveyCommand request
    ) {
        return surveyService.submitSurvey(surveyPeriodId, request, actor);
    }

    @PostMapping("/surveys/{surveyPeriodId}/decline")
    public SurveyCompletionView declineSurvey(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID surveyPeriodId
    ) {
        return surveyService.declineSurvey(surveyPeriodId, actor);
    }

    @PostMapping("/admin/survey-periods")
    @ResponseStatus(HttpStatus.CREATED)
    public PendingSurveyView createPlatformPeriod(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @RequestBody CreateSurveyPeriodCommand request
    ) {
        return surveyService.createPlatformPeriod(request, actor);
    }
}
