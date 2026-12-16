package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.CourseClosureAuditEntity;
import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.FinalAcademicStatus;
import com.codepath.gamification.domain.repository.CourseClosureAuditRepository;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.service.RankingService.CourseRankingView;
import com.codepath.gamification.domain.service.RankingService.RankingEntryView;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.GatewayAuthFilter;
import com.codepath.gamification.security.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cierre academico manual por curso, exportacion segura (CSV anti formula-injection / JSON),
 * auditoria y hook bloqueante hacia ms-academic (RF-RNK-10, RF-RNK-12..13, RF-CUR-08b).
 */
@Service
public class CourseClosureService {

    private final CourseGamificationConfigRepository courseConfigRepository;
    private final CourseStudentWalletRepository walletRepository;
    private final CourseClosureAuditRepository auditRepository;
    private final RankingService rankingService;
    private final GamificationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CourseClosureService(
            CourseGamificationConfigRepository courseConfigRepository,
            CourseStudentWalletRepository walletRepository,
            CourseClosureAuditRepository auditRepository,
            RankingService rankingService,
            GamificationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.courseConfigRepository = courseConfigRepository;
        this.walletRepository = walletRepository;
        this.auditRepository = auditRepository;
        this.rankingService = rankingService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CourseClosureOverviewView getClosureOverview(UUID courseId, AuthenticatedUser actor) {
        CourseGamificationConfigEntity config = requireAuthorizedCourseManager(courseId, actor);
        return buildOverview(courseId, config, actor);
    }

    @Transactional(readOnly = true)
    public StudentFinalResultView getMyFinalResult(UUID courseId, AuthenticatedUser actor) {
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, actor.userId())
                .orElseThrow(() -> DomainException.notFound("WALLET_NOT_FOUND",
                        "No existe registro del alumno en este curso."));
        boolean confirmed = config.isGradesConfirmed() && wallet.getFinalAcademicStatus() != null;
        if (!confirmed) {
            return new StudentFinalResultView(
                    courseId,
                    false,
                    false,
                    wallet.isSurveyGateSatisfied(),
                    null,
                    null
            );
        }
        if (!wallet.isSurveyGateSatisfied()) {
            throw DomainException.forbidden("SURVEY_GATE_REQUIRED",
                    "Debes completar o declinar la encuesta CSAT de cierre del curso antes de visualizar tu resultado academico final.");
        }
        return new StudentFinalResultView(
                courseId,
                true,
                true,
                true,
                wallet.getFinalAcademicStatus(),
                wallet.getFinalStatusConfirmedAt()
        );
    }

    @Transactional
    public CourseClosureOverviewView confirmClosure(
            UUID courseId,
            List<StudentGradeInput> grades,
            AuthenticatedUser actor
    ) {
        CourseGamificationConfigEntity config = requireAuthorizedCourseManager(courseId, actor);
        if ("ARCHIVED".equalsIgnoreCase(config.getCourseStatus())) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY",
                    "El curso esta archivado y no admite cambios en las notas de cierre.");
        }
        if (grades == null) {
            throw DomainException.badRequest("CLOSURE_GRADES_REQUIRED",
                    "Debe informar el estado academico final de todos los alumnos del curso.");
        }

        List<CourseStudentWalletEntity> wallets = walletRepository.findByCourseId(courseId);
        Map<UUID, CourseStudentWalletEntity> walletsByStudent = new LinkedHashMap<>();
        for (CourseStudentWalletEntity wallet : wallets) {
            walletsByStudent.put(wallet.getStudentUserId(), wallet);
        }

        Map<UUID, FinalAcademicStatus> parsedGrades = new LinkedHashMap<>();
        for (StudentGradeInput item : grades) {
            if (item == null || item.studentUserId() == null) {
                throw DomainException.badRequest("INVALID_STUDENT_ID", "Cada registro debe incluir studentUserId.");
            }
            if (parsedGrades.containsKey(item.studentUserId())) {
                throw DomainException.badRequest("DUPLICATE_STUDENT_GRADE",
                        "Alumno duplicado en el cierre: " + item.studentUserId());
            }
            FinalAcademicStatus parsedStatus;
            try {
                parsedStatus = FinalAcademicStatus.parseStrict(item.finalAcademicStatus());
            } catch (IllegalArgumentException ex) {
                throw DomainException.badRequest("INVALID_FINAL_ACADEMIC_STATUS",
                        "Estado academico invalido: " + item.finalAcademicStatus());
            }
            if (parsedStatus == null) {
                throw DomainException.badRequest("INVALID_FINAL_ACADEMIC_STATUS",
                        "Cada alumno debe tener un estado academico final valido.");
            }
            if (!walletsByStudent.containsKey(item.studentUserId())) {
                throw DomainException.badRequest("UNKNOWN_COURSE_STUDENT",
                        "El alumno " + item.studentUserId() + " no pertenece al curso.");
            }
            parsedGrades.put(item.studentUserId(), parsedStatus);
        }

        if (parsedGrades.size() != walletsByStudent.size()) {
            throw DomainException.badRequest("INCOMPLETE_COURSE_CLOSURE",
                    "Faltan estados finales por asignar: el cierre requiere el 100% de los alumnos ("
                            + parsedGrades.size() + "/" + walletsByStudent.size() + ").");
        }

        Instant now = clock.instant();
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (FinalAcademicStatus s : FinalAcademicStatus.values()) {
            statusCounts.put(s.name(), 0L);
        }

        for (CourseStudentWalletEntity wallet : wallets) {
            FinalAcademicStatus status = parsedGrades.get(wallet.getStudentUserId());
            wallet.assignFinalAcademicStatus(status.name(), actor.userId(), now);
            statusCounts.computeIfPresent(status.name(), (k, v) -> v + 1L);
        }
        walletRepository.saveAll(wallets);

        config.markGradesConfirmed(actor.userId(), now);
        courseConfigRepository.save(config);

        ObjectNode summaryJson = objectMapper.createObjectNode();
        summaryJson.put("totalStudents", wallets.size());
        summaryJson.set("statusCounts", objectMapper.valueToTree(statusCounts));
        auditRepository.save(CourseClosureAuditEntity.record(
                courseId,
                actor.userId(),
                "COURSE_GRADES_CONFIRMED",
                summaryJson,
                MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID),
                now
        ));

        eventPublisher.publishCourseGradesConfirmed(courseId, actor.userId(), wallets.size(), statusCounts, now);
        return buildOverview(courseId, config, actor);
    }

    @Transactional(readOnly = true)
    public boolean isClosureConfirmed(UUID courseId) {
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId).orElse(null);
        if (config == null || !config.isGradesConfirmed()) {
            return false;
        }
        return walletRepository.findByCourseId(courseId).stream()
                .noneMatch(w -> w.getFinalAcademicStatus() == null || w.getFinalAcademicStatus().isBlank());
    }

    @Transactional(readOnly = true)
    public byte[] exportClosureCsv(UUID courseId, AuthenticatedUser actor) {
        CourseClosureOverviewView overview = getClosureOverview(courseId, actor);
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM para Excel
        sb.append("position,student_user_id,legajo,email,total_xp,level,historical_lives_lost,")
                .append("completed_mandatory,total_mandatory,zone,promotion_candidate,final_academic_status\r\n");

        for (ClosureRowView row : overview.students()) {
            sb.append(row.position()).append(',')
                    .append(csvCell(row.studentUserId() != null ? row.studentUserId().toString() : "")).append(',')
                    .append(csvCell(row.legajo())).append(',')
                    .append(csvCell(row.email())).append(',')
                    .append(row.totalXp()).append(',')
                    .append(row.level()).append(',')
                    .append(row.historicalLivesLost()).append(',')
                    .append(row.completedMandatoryCount()).append(',')
                    .append(row.totalMandatoryCount()).append(',')
                    .append(csvCell(row.zone())).append(',')
                    .append(row.promotionCandidate()).append(',')
                    .append(csvCell(row.finalAcademicStatus() != null ? row.finalAcademicStatus() : "PENDING"))
                    .append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private CourseClosureOverviewView buildOverview(
            UUID courseId,
            CourseGamificationConfigEntity config,
            AuthenticatedUser actor
    ) {
        CourseRankingView ranking = rankingService.getCourseRanking(courseId, actor);
        Map<UUID, CourseStudentWalletEntity> walletsByStudent = new LinkedHashMap<>();
        for (CourseStudentWalletEntity wallet : walletRepository.findByCourseId(courseId)) {
            walletsByStudent.put(wallet.getStudentUserId(), wallet);
        }

        int pendingCount = 0;
        List<ClosureRowView> rows = new java.util.ArrayList<>(ranking.entries().size());
        for (RankingEntryView entry : ranking.entries()) {
            CourseStudentWalletEntity w = walletsByStudent.get(entry.studentUserId());
            String finalStatus = w != null ? w.getFinalAcademicStatus() : null;
            if (finalStatus == null || finalStatus.isBlank()) {
                pendingCount++;
            }
            String suggested = entry.promotionCandidate()
                    ? FinalAcademicStatus.PROMOCIONADO.name()
                    : FinalAcademicStatus.REGULAR.name();
            rows.add(new ClosureRowView(
                    entry.position(),
                    entry.studentUserId(),
                    entry.legajo(),
                    entry.email(),
                    entry.totalXp(),
                    entry.level(),
                    entry.historicalLivesLost(),
                    entry.completedMandatoryCount(),
                    entry.totalMandatoryCount(),
                    entry.zone(),
                    entry.promotionCandidate(),
                    suggested,
                    finalStatus,
                    w != null ? w.getFinalStatusConfirmedBy() : null,
                    w != null ? w.getFinalStatusConfirmedAt() : null
            ));
        }

        boolean confirmed = config.isGradesConfirmed() && pendingCount == 0;
        return new CourseClosureOverviewView(
                courseId,
                config.getCourseTitle(),
                config.getCourseStatus(),
                confirmed,
                config.getConfirmedBy(),
                config.getConfirmedAt(),
                rows.size(),
                pendingCount,
                rows
        );
    }

    private CourseGamificationConfigEntity requireAuthorizedCourseManager(UUID courseId, AuthenticatedUser actor) {
        if (actor.role() == Role.ALUMNO) {
            throw DomainException.forbidden("COURSE_CLOSURE_FORBIDDEN",
                    "Solo ADMIN o PROFESOR titular pueden gestionar el cierre academico.");
        }
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (actor.role() == Role.PROFESOR && !actor.userId().equals(config.getProfessorId())) {
            throw DomainException.forbidden("COURSE_CLOSURE_FORBIDDEN",
                    "Solo el profesor titular o ADMIN pueden gestionar el cierre academico.");
        }
        return config;
    }

    /**
     * Neutraliza CSV Formula Injection anteprefijando comilla simple cuando empieza con caracteres de formula
     * (=, +, -, @, \t, \r o primer no-blanco peligroso) y aplica escape RFC 4180.
     */
    private String csvCell(String raw) {
        String value = raw == null ? "" : raw;
        if (!value.isEmpty()) {
            char first = value.charAt(0);
            String trimmed = value.stripLeading();
            char firstNonWs = trimmed.isEmpty() ? '\0' : trimmed.charAt(0);
            if (isFormulaPrefix(first) || isFormulaPrefix(firstNonWs)) {
                value = "'" + value;
            }
        }
        boolean needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r");
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private boolean isFormulaPrefix(char ch) {
        return ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r';
    }

    public record StudentGradeInput(UUID studentUserId, String finalAcademicStatus) {
    }

    public record ClosureRowView(
            int position,
            UUID studentUserId,
            String legajo,
            String email,
            int totalXp,
            int level,
            int historicalLivesLost,
            int completedMandatoryCount,
            int totalMandatoryCount,
            String zone,
            boolean promotionCandidate,
            String suggestedStatus,
            String finalAcademicStatus,
            UUID confirmedBy,
            Instant confirmedAt
    ) {
    }

    public record CourseClosureOverviewView(
            UUID courseId,
            String courseTitle,
            String courseStatus,
            boolean confirmed,
            UUID confirmedBy,
            Instant confirmedAt,
            int totalStudents,
            int pendingCount,
            List<ClosureRowView> students
    ) {
    }

    public record StudentFinalResultView(
            UUID courseId,
            boolean gradesConfirmed,
            boolean surveyGateRequired,
            boolean surveyGateSatisfied,
            String finalAcademicStatus,
            Instant confirmedAt
    ) {
    }
}
