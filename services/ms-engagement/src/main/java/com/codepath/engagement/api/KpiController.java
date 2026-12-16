package com.codepath.engagement.api;

import com.codepath.engagement.domain.service.KpiAggregationService;
import com.codepath.engagement.domain.service.KpiAggregationService.AdminKpisView;
import com.codepath.engagement.domain.service.KpiAggregationService.CourseKpisView;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.GatewayAuthFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/engagement")
public class KpiController {

    private final KpiAggregationService kpiAggregationService;

    public KpiController(KpiAggregationService kpiAggregationService) {
        this.kpiAggregationService = kpiAggregationService;
    }

    @GetMapping("/courses/{courseId}/kpis")
    public CourseKpisView getCourseKpis(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return kpiAggregationService.getCourseKpis(courseId, actor);
    }

    @GetMapping("/admin/kpis")
    public AdminKpisView getAdminKpis(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @RequestParam(required = false) String periodCode
    ) {
        return kpiAggregationService.getAdminKpis(periodCode, actor);
    }
}
