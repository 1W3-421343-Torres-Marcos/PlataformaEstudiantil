package com.codepath.engagement.domain.service;

import com.codepath.engagement.domain.model.CourseEngagementProjectionEntity;
import com.codepath.engagement.domain.model.SurveyCompletionStatus;
import com.codepath.engagement.domain.model.SurveyKind;
import com.codepath.engagement.domain.model.SurveyPeriodEntity;
import com.codepath.engagement.domain.repository.CourseEngagementProjectionRepository;
import com.codepath.engagement.domain.repository.CourseEnrollmentProjectionRepository;
import com.codepath.engagement.domain.repository.SurveyCompletionRepository;
import com.codepath.engagement.domain.repository.SurveyPeriodRepository;
import com.codepath.engagement.infrastructure.cache.ParameterCacheReader;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository;
import com.codepath.engagement.infrastructure.persistence.SurveysAnonRepository.AnonymousSurveyRow;
import com.codepath.engagement.security.AuthenticatedUser;
import com.codepath.engagement.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Agregacion automatica de KPI-01..07 con regla estricta de cierre y umbral PAR-18 (RF-ENC-10..11).
 * Las abstenciones ("prefiero no responder") quedan fuera del denominador CSAT y se reportan aparte.
 */
@Service
public class KpiAggregationService {

    private final CourseEngagementProjectionRepository courseRepository;
    private final CourseEnrollmentProjectionRepository enrollmentRepository;
    private final SurveyPeriodRepository surveyPeriodRepository;
    private final SurveyCompletionRepository surveyCompletionRepository;
    private final SurveysAnonRepository surveysAnonRepository;
    private final ParameterCacheReader parameterCacheReader;

    public KpiAggregationService(
            CourseEngagementProjectionRepository courseRepository,
            CourseEnrollmentProjectionRepository enrollmentRepository,
            SurveyPeriodRepository surveyPeriodRepository,
            SurveyCompletionRepository surveyCompletionRepository,
            SurveysAnonRepository surveysAnonRepository,
            ParameterCacheReader parameterCacheReader
    ) {
        this.courseRepository = courseRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.surveyPeriodRepository = surveyPeriodRepository;
        this.surveyCompletionRepository = surveyCompletionRepository;
        this.surveysAnonRepository = surveysAnonRepository;
        this.parameterCacheReader = parameterCacheReader;
    }

    @Transactional(readOnly = true)
    public CourseKpisView getCourseKpis(UUID courseId, AuthenticatedUser actor) {
        if (actor.role() == Role.ALUMNO) {
            throw DomainException.forbidden("COURSE_KPI_FORBIDDEN",
                    "Solo ADMIN o PROFESOR titular pueden consultar los KPIs del curso.");
        }
        CourseEngagementProjectionEntity course = courseRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (actor.role() == Role.PROFESOR && !courseIdMatchesProfessor(course, actor.userId())) {
            throw DomainException.forbidden("COURSE_KPI_FORBIDDEN",
                    "Solo el profesor titular del curso o ADMIN pueden consultar estos KPIs.");
        }

        int minRequired = parameterCacheReader.getPar18MinSurveyResponses();
        int enrolledCount = Math.max(course.getEnrolledCount(), (int) enrollmentRepository.countByIdCourseId(courseId));

        SurveyPeriodEntity period = surveyPeriodRepository
                .findBySurveyKindAndTargetScopeId(SurveyKind.COURSE_CLOSING, courseId.toString())
                .orElse(null);

        long completedCount = 0L;
        long abstentionsCount = 0L;
        if (period != null) {
            completedCount = surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                    period.getId(), SurveyCompletionStatus.COMPLETED);
            abstentionsCount = surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                    period.getId(), SurveyCompletionStatus.DECLINED);
        }

        List<AnonymousSurveyRow> anonRows = surveysAnonRepository
                .findByKindAndScope(SurveyKind.COURSE_CLOSING.name(), courseId.toString());

        boolean closed = course.isGradesConfirmed() || "ARCHIVED".equalsIgnoreCase(course.getCourseStatus());
        CsatSummaryView kpi01 = buildCsatSummary("KPI-01", closed, minRequired, completedCount, abstentionsCount, anonRows);

        int eligible = Math.max(enrolledCount, (int) (completedCount + abstentionsCount));
        SurveyComplianceKpiView kpi03 = buildComplianceKpi(eligible, completedCount, abstentionsCount);

        CourseCounters aggregated = extractCounters(course);
        MandatoryCompletionKpiView kpi04 = buildMandatoryKpi(eligible, aggregated);
        AcademicOutcomesKpiView kpi05 = buildOutcomesKpi(course.getStatusCountsJson());
        RetentionRecoveryKpiView kpi06 = buildRetentionKpi(eligible, course.getStatusCountsJson(), aggregated);
        AiAutonomyIntegrityKpiView kpi07 = buildAiKpi(aggregated);

        return new CourseKpisView(
                course.getCourseId(),
                course.getTitle(),
                course.getCourseStatus(),
                course.isGradesConfirmed(),
                eligible,
                kpi01,
                kpi03,
                kpi04,
                kpi05,
                kpi06,
                kpi07
        );
    }

    @Transactional(readOnly = true)
    public AdminKpisView getAdminKpis(String periodCode, AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED",
                    "Solo ADMIN puede consultar el tablero global de KPIs.");
        }

        int minRequired = parameterCacheReader.getPar18MinSurveyResponses();
        String cleanPeriod = StringUtils.hasText(periodCode) ? periodCode.trim() : null;

        // KPI-02: Plataforma (PLATFORM_30D + PLATFORM_PERIOD o filtro por periodCode)
        long platformCompleted = 0L;
        long platformAbstentions = 0L;
        List<AnonymousSurveyRow> platformRows;

        if (cleanPeriod != null) {
            SurveyPeriodEntity period = surveyPeriodRepository
                    .findBySurveyKindAndTargetScopeId(SurveyKind.PLATFORM_PERIOD, cleanPeriod)
                    .orElse(null);
            if (period != null) {
                platformCompleted = surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                        period.getId(), SurveyCompletionStatus.COMPLETED);
                platformAbstentions = surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                        period.getId(), SurveyCompletionStatus.DECLINED);
            }
            platformRows = surveysAnonRepository.findByKindAndScope(SurveyKind.PLATFORM_PERIOD.name(), cleanPeriod);
        } else {
            List<SurveyPeriodEntity> platformPeriods = new ArrayList<>();
            surveyPeriodRepository.findBySurveyKindAndTargetScopeId(SurveyKind.PLATFORM_30D, "PLATFORM_30D")
                    .ifPresent(platformPeriods::add);
            platformPeriods.addAll(surveyPeriodRepository.findBySurveyKindAndActiveTrue(SurveyKind.PLATFORM_PERIOD));
            for (SurveyPeriodEntity p : platformPeriods) {
                platformCompleted += surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                        p.getId(), SurveyCompletionStatus.COMPLETED);
                platformAbstentions += surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                        p.getId(), SurveyCompletionStatus.DECLINED);
            }
            platformRows = surveysAnonRepository.findByKinds(
                    List.of(SurveyKind.PLATFORM_30D.name(), SurveyKind.PLATFORM_PERIOD.name()));
        }

        CsatSummaryView kpi02 = buildCsatSummary(
                "KPI-02", true, minRequired, platformCompleted, platformAbstentions, platformRows);

        // Resumen agregado de cursos (KPI-01 global + KPI-03..07)
        List<CourseEngagementProjectionEntity> allCourses = courseRepository.findAll();
        int closedCourses = 0;
        int totalEnrolled = 0;
        long allCourseCompleted = 0L;
        long allCourseAbstentions = 0L;
        CourseCounters totalCounters = new CourseCounters();
        StatusTotals statusTotals = new StatusTotals();

        for (CourseEngagementProjectionEntity c : allCourses) {
            boolean closed = c.isGradesConfirmed() || "ARCHIVED".equalsIgnoreCase(c.getCourseStatus());
            if (closed) {
                closedCourses++;
            }
            int enrolled = Math.max(c.getEnrolledCount(), (int) enrollmentRepository.countByIdCourseId(c.getCourseId()));
            totalEnrolled += enrolled;
            totalCounters.add(extractCounters(c));
            statusTotals.add(c.getStatusCountsJson());
        }

        for (SurveyPeriodEntity cp : surveyPeriodRepository.findBySurveyKindAndActiveTrue(SurveyKind.COURSE_CLOSING)) {
            allCourseCompleted += surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                    cp.getId(), SurveyCompletionStatus.COMPLETED);
            allCourseAbstentions += surveyCompletionRepository.countBySurveyPeriodIdAndStatus(
                    cp.getId(), SurveyCompletionStatus.DECLINED);
        }
        List<AnonymousSurveyRow> allCourseAnonRows = surveysAnonRepository.findByKinds(List.of(SurveyKind.COURSE_CLOSING.name()));
        CsatSummaryView kpi01Global = buildCsatSummary(
                "KPI-01", closedCourses > 0, minRequired, allCourseCompleted, allCourseAbstentions, allCourseAnonRows);

        int eligibleCourses = Math.max(totalEnrolled, (int) (allCourseCompleted + allCourseAbstentions));
        SurveyComplianceKpiView kpi03 = buildComplianceKpi(eligibleCourses, allCourseCompleted, allCourseAbstentions);
        MandatoryCompletionKpiView kpi04 = buildMandatoryKpi(eligibleCourses, totalCounters);
        AcademicOutcomesKpiView kpi05 = buildOutcomesKpi(statusTotals);
        RetentionRecoveryKpiView kpi06 = buildRetentionKpi(eligibleCourses, statusTotals, totalCounters);
        AiAutonomyIntegrityKpiView kpi07 = buildAiKpi(totalCounters);

        return new AdminKpisView(
                cleanPeriod,
                allCourses.size(),
                closedCourses,
                totalEnrolled,
                kpi01Global,
                kpi02,
                kpi03,
                kpi04,
                kpi05,
                kpi06,
                kpi07
        );
    }

    private CsatSummaryView buildCsatSummary(
            String kpiCode,
            boolean scopeReady,
            int minRequired,
            long completedCount,
            long abstentionsCount,
            List<AnonymousSurveyRow> anonRows
    ) {
        if (!scopeReady) {
            return new CsatSummaryView(
                    kpiCode,
                    false,
                    "COURSE_NOT_CLOSED",
                    minRequired,
                    completedCount,
                    abstentionsCount,
                    null,
                    null,
                    null,
                    null,
                    List.of()
            );
        }
        int effectiveCount = anonRows.size();
        if (effectiveCount < minRequired) {
            return new CsatSummaryView(
                    kpiCode,
                    false,
                    "INSUFFICIENT_RESPONSES",
                    minRequired,
                    Math.max(completedCount, effectiveCount),
                    abstentionsCount,
                    null,
                    null,
                    null,
                    null,
                    List.of()
            );
        }

        double sum1 = 0.0;
        double sum2 = 0.0;
        double sum3 = 0.0;
        List<String> comments = new ArrayList<>();
        for (AnonymousSurveyRow row : anonRows) {
            sum1 += row.dim1Score();
            sum2 += row.dim2Score();
            sum3 += row.dim3Score();
            if (StringUtils.hasText(row.commentText())) {
                comments.add(row.commentText().trim());
            }
        }
        double dim1Avg = round2(sum1 / effectiveCount);
        double dim2Avg = round2(sum2 / effectiveCount);
        double dim3Avg = round2(sum3 / effectiveCount);
        double globalAvg = round2((dim1Avg + dim2Avg + dim3Avg) / 3.0);

        return new CsatSummaryView(
                kpiCode,
                true,
                null,
                minRequired,
                effectiveCount,
                abstentionsCount,
                globalAvg,
                dim1Avg,
                dim2Avg,
                dim3Avg,
                comments
        );
    }

    private SurveyComplianceKpiView buildComplianceKpi(int eligibleCount, long completedCount, long abstentionsCount) {
        long totalParticipations = completedCount + abstentionsCount;
        double responseRate = eligibleCount > 0
                ? round2(Math.min(100.0, (double) totalParticipations * 100.0 / eligibleCount))
                : 0.0;
        double effectivePercent = eligibleCount > 0
                ? round2(Math.min(100.0, (double) completedCount * 100.0 / eligibleCount))
                : 0.0;
        double abstentionPercent = eligibleCount > 0
                ? round2(Math.min(100.0, (double) abstentionsCount * 100.0 / eligibleCount))
                : 0.0;
        return new SurveyComplianceKpiView(
                eligibleCount,
                completedCount,
                abstentionsCount,
                responseRate,
                effectivePercent,
                abstentionPercent
        );
    }

    private MandatoryCompletionKpiView buildMandatoryKpi(int eligibleCount, CourseCounters counters) {
        int expectedTotal = eligibleCount * counters.mandatoryChallengesCount;
        double mandatoryPercent = expectedTotal > 0
                ? round2(Math.min(100.0, (double) counters.mandatoryCompletions * 100.0 / expectedTotal))
                : 0.0;
        double passRate = counters.challengesSubmitted > 0
                ? round2(Math.min(100.0, (double) counters.challengesCompleted * 100.0 / counters.challengesSubmitted))
                : 0.0;
        return new MandatoryCompletionKpiView(
                counters.mandatoryChallengesCount,
                counters.mandatoryCompletions,
                counters.challengesSubmitted,
                counters.challengesCompleted,
                counters.challengesFailed,
                mandatoryPercent,
                passRate
        );
    }

    private AcademicOutcomesKpiView buildOutcomesKpi(JsonNode statusCountsJson) {
        StatusTotals totals = new StatusTotals();
        totals.add(statusCountsJson);
        return buildOutcomesKpi(totals);
    }

    private AcademicOutcomesKpiView buildOutcomesKpi(StatusTotals totals) {
        int totalGraded = totals.total();
        double promoRate = totalGraded > 0 ? round2((double) totals.promocionado * 100.0 / totalGraded) : 0.0;
        double regOrBetterRate = totalGraded > 0
                ? round2((double) (totals.promocionado + totals.regular) * 100.0 / totalGraded)
                : 0.0;
        return new AcademicOutcomesKpiView(
                totalGraded,
                totals.promocionado,
                totals.regular,
                totals.noRegular,
                totals.abandono,
                promoRate,
                regOrBetterRate
        );
    }

    private RetentionRecoveryKpiView buildRetentionKpi(int eligibleCount, JsonNode statusCountsJson, CourseCounters counters) {
        StatusTotals totals = new StatusTotals();
        totals.add(statusCountsJson);
        return buildRetentionKpi(eligibleCount, totals, counters);
    }

    private RetentionRecoveryKpiView buildRetentionKpi(int eligibleCount, StatusTotals totals, CourseCounters counters) {
        int base = totals.total() > 0 ? totals.total() : eligibleCount;
        double retentionRate = base > 0
                ? round2(Math.max(0.0, (double) (base - totals.abandono) * 100.0 / base))
                : 100.0;
        double recoveryRate = counters.zeroLivesEpisodes > 0
                ? round2(Math.min(100.0, (double) counters.lifeRecoveriesCompleted * 100.0 / counters.zeroLivesEpisodes))
                : 100.0;
        return new RetentionRecoveryKpiView(
                retentionRate,
                counters.zeroLivesEpisodes,
                counters.lifeRecoveriesCompleted,
                recoveryRate
        );
    }

    private AiAutonomyIntegrityKpiView buildAiKpi(CourseCounters counters) {
        double avgModifier = counters.aiEvaluationsCount > 0
                ? round2(counters.aiModifierSum / counters.aiEvaluationsCount)
                : 0.0;
        int totalActivity = counters.challengesSubmitted + counters.aiEvaluationsCount;
        double cleanRate = totalActivity > 0
                ? round2(Math.max(0.0, 100.0 - ((double) counters.jailbreakIncidentsCount * 100.0 / totalActivity)))
                : (counters.jailbreakIncidentsCount == 0 ? 100.0 : 0.0);
        return new AiAutonomyIntegrityKpiView(
                counters.aiEvaluationsCount,
                avgModifier,
                counters.jailbreakIncidentsCount,
                cleanRate
        );
    }

    private boolean courseIdMatchesProfessor(CourseEngagementProjectionEntity course, UUID actorId) {
        return course.getProfessorId() != null && course.getProfessorId().equals(actorId);
    }

    private CourseCounters extractCounters(CourseEngagementProjectionEntity course) {
        CourseCounters c = new CourseCounters();
        JsonNode json = course.getKpiCountersJson();
        if (json != null && json.isObject()) {
            c.mandatoryChallengesCount = json.path("mandatoryChallengesCount").asInt(0);
            c.mandatoryCompletions = json.path("mandatoryCompletions").asInt(0);
            c.challengesSubmitted = json.path("challengesSubmitted").asInt(0);
            c.challengesCompleted = json.path("challengesCompleted").asInt(0);
            c.challengesFailed = json.path("challengesFailed").asInt(0);
            c.zeroLivesEpisodes = json.path("zeroLivesEpisodes").asInt(0);
            c.lifeRecoveriesCompleted = json.path("lifeRecoveriesCompleted").asInt(0);
            c.aiEvaluationsCount = json.path("aiEvaluationsCount").asInt(0);
            c.aiModifierSum = json.path("aiModifierSum").asDouble(0.0);
            c.jailbreakIncidentsCount = json.path("jailbreakIncidentsCount").asInt(0);
        }
        return c;
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static class CourseCounters {
        int mandatoryChallengesCount;
        int mandatoryCompletions;
        int challengesSubmitted;
        int challengesCompleted;
        int challengesFailed;
        int zeroLivesEpisodes;
        int lifeRecoveriesCompleted;
        int aiEvaluationsCount;
        double aiModifierSum;
        int jailbreakIncidentsCount;

        void add(CourseCounters other) {
            this.mandatoryChallengesCount += other.mandatoryChallengesCount;
            this.mandatoryCompletions += other.mandatoryCompletions;
            this.challengesSubmitted += other.challengesSubmitted;
            this.challengesCompleted += other.challengesCompleted;
            this.challengesFailed += other.challengesFailed;
            this.zeroLivesEpisodes += other.zeroLivesEpisodes;
            this.lifeRecoveriesCompleted += other.lifeRecoveriesCompleted;
            this.aiEvaluationsCount += other.aiEvaluationsCount;
            this.aiModifierSum += other.aiModifierSum;
            this.jailbreakIncidentsCount += other.jailbreakIncidentsCount;
        }
    }

    private static class StatusTotals {
        int promocionado;
        int regular;
        int noRegular;
        int abandono;

        void add(JsonNode json) {
            if (json == null || !json.isObject()) {
                return;
            }
            this.promocionado += json.path("PROMOCIONADO").asInt(0);
            this.regular += json.path("REGULAR").asInt(0);
            this.noRegular += json.path("NO_REGULAR").asInt(0);
            this.abandono += json.path("ABANDONO").asInt(0);
        }

        int total() {
            return promocionado + regular + noRegular + abandono;
        }
    }

    public record CsatSummaryView(
            String kpiCode,
            boolean csatVisible,
            String hiddenReason,
            int minRequiredResponses,
            long completedCount,
            long abstentionsCount,
            Double globalAverage,
            Double dim1Average,
            Double dim2Average,
            Double dim3Average,
            List<String> comments
    ) {
    }

    public record SurveyComplianceKpiView(
            int eligibleCount,
            long completedCount,
            long abstentionsCount,
            double responseRatePercent,
            double effectiveAnswerPercent,
            double abstentionPercent
    ) {
    }

    public record MandatoryCompletionKpiView(
            int mandatoryChallengesCount,
            int mandatoryCompletions,
            int challengesSubmitted,
            int challengesCompleted,
            int challengesFailed,
            double mandatoryCompletionPercent,
            double submissionPassRatePercent
    ) {
    }

    public record AcademicOutcomesKpiView(
            int totalGraded,
            int promocionadoCount,
            int regularCount,
            int noRegularCount,
            int abandonoCount,
            double promotionRatePercent,
            double regularityOrBetterPercent
    ) {
    }

    public record RetentionRecoveryKpiView(
            double retentionRatePercent,
            int zeroLivesEpisodes,
            int lifeRecoveriesCompleted,
            double recoverySuccessPercent
    ) {
    }

    public record AiAutonomyIntegrityKpiView(
            int aiEvaluationsCount,
            double averageAiModifierPercent,
            int jailbreakIncidentsCount,
            double cleanActivityPercent
    ) {
    }

    public record CourseKpisView(
            UUID courseId,
            String courseTitle,
            String courseStatus,
            boolean gradesConfirmed,
            int enrolledCount,
            CsatSummaryView kpi01CourseCsat,
            SurveyComplianceKpiView kpi03SurveyCompliance,
            MandatoryCompletionKpiView kpi04MandatoryCompletion,
            AcademicOutcomesKpiView kpi05AcademicOutcomes,
            RetentionRecoveryKpiView kpi06RetentionRecovery,
            AiAutonomyIntegrityKpiView kpi07AiAutonomyIntegrity
    ) {
    }

    public record AdminKpisView(
            String periodCode,
            int totalCourses,
            int closedCourses,
            int totalEnrolled,
            CsatSummaryView kpi01GlobalCourseCsat,
            CsatSummaryView kpi02PlatformCsat,
            SurveyComplianceKpiView kpi03SurveyCompliance,
            MandatoryCompletionKpiView kpi04MandatoryCompletion,
            AcademicOutcomesKpiView kpi05AcademicOutcomes,
            RetentionRecoveryKpiView kpi06RetentionRecovery,
            AiAutonomyIntegrityKpiView kpi07AiAutonomyIntegrity
    ) {
    }
}
