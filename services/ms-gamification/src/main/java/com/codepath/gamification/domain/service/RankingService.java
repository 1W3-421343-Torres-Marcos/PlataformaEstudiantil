package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.model.CourseMandatoryChallengeEntity;
import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.StudentCompletedChallengeEntity;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.domain.repository.CourseMandatoryChallengeRepository;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.StudentCompletedChallengeRepository;
import com.codepath.gamification.domain.service.LevelCalculatorService.LevelProgress;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Ranking determinista por curso con desempate en cascada, corte P90/P10 (>=10 alumnos),
 * candidato a promocion dinamico y enmascaramiento server-side para ALUMNO (RF-RNK-01..11).
 */
@Service
public class RankingService {

    public static final int MIN_STUDENTS_FOR_PERCENTILES = 10;
    private static final int VISIBLE_BOUNDARY_ROWS = 3;

    private static final Comparator<CourseStudentWalletEntity> RANKING_COMPARATOR =
            Comparator.comparingInt(CourseStudentWalletEntity::getTotalXp).reversed()
                    .thenComparing(Comparator.comparingInt(CourseStudentWalletEntity::getBadgesCount).reversed())
                    .thenComparingInt(CourseStudentWalletEntity::getHistoricalLivesLost)
                    .thenComparing(Comparator.comparingInt(CourseStudentWalletEntity::getCompletedChallengesCount).reversed())
                    .thenComparing(w -> w.getLegajo() == null ? "" : w.getLegajo().trim().toLowerCase())
                    .thenComparing(CourseStudentWalletEntity::getStudentUserId);

    private final CourseGamificationConfigRepository courseConfigRepository;
    private final CourseStudentWalletRepository walletRepository;
    private final CourseMandatoryChallengeRepository mandatoryChallengeRepository;
    private final StudentCompletedChallengeRepository completedChallengeRepository;
    private final LevelCalculatorService levelCalculatorService;
    private final GamificationEventPublisher eventPublisher;

    public RankingService(
            CourseGamificationConfigRepository courseConfigRepository,
            CourseStudentWalletRepository walletRepository,
            CourseMandatoryChallengeRepository mandatoryChallengeRepository,
            StudentCompletedChallengeRepository completedChallengeRepository,
            LevelCalculatorService levelCalculatorService,
            GamificationEventPublisher eventPublisher
    ) {
        this.courseConfigRepository = courseConfigRepository;
        this.walletRepository = walletRepository;
        this.mandatoryChallengeRepository = mandatoryChallengeRepository;
        this.completedChallengeRepository = completedChallengeRepository;
        this.levelCalculatorService = levelCalculatorService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Recalcula zonas P90/P10/NEUTRAL desde el flujo de escritura (nunca en GET /ranking)
     * y publica ranking.zone.changed cuando cambia la zona de algun alumno.
     */
    public void recomputeZonesAndEmitChanges(UUID courseId, Instant now) {
        List<CourseStudentWalletEntity> sorted = new ArrayList<>(walletRepository.findByCourseId(courseId));
        if (sorted.isEmpty()) {
            return;
        }
        sorted.sort(RANKING_COMPARATOR);

        int totalStudents = sorted.size();
        boolean percentilesActive = totalStudents >= MIN_STUDENTS_FOR_PERCENTILES;
        int cutSize = computeCutSize(totalStudents, percentilesActive);

        for (int i = 0; i < totalStudents; i++) {
            CourseStudentWalletEntity wallet = sorted.get(i);
            int position = i + 1;
            String newZone = computeZone(position, totalStudents, percentilesActive, cutSize);
            String previousZone = wallet.getLastRankingZone() != null ? wallet.getLastRankingZone() : "NEUTRAL";
            if (!newZone.equals(previousZone)) {
                wallet.updateLastRankingZone(newZone, now);
                walletRepository.save(wallet);
                eventPublisher.publishRankingZoneChanged(
                        courseId,
                        wallet.getStudentUserId(),
                        previousZone,
                        newZone,
                        position,
                        totalStudents
                );
            }
        }

        List<UUID> borderStudentIds = computeP90BorderStudentIds(sorted, cutSize);
        eventPublisher.publishRankingP90BorderUpdated(courseId, totalStudents, cutSize, borderStudentIds);
    }

    @Transactional(readOnly = true)
    public P90BorderView getP90BorderStudentsInternal(UUID courseId) {
        List<CourseStudentWalletEntity> sorted = new ArrayList<>(walletRepository.findByCourseId(courseId));
        sorted.sort(RANKING_COMPARATOR);
        int totalStudents = sorted.size();
        boolean percentilesActive = totalStudents >= MIN_STUDENTS_FOR_PERCENTILES;
        int cutSize = computeCutSize(totalStudents, percentilesActive);
        List<UUID> borderStudentIds = computeP90BorderStudentIds(sorted, cutSize);
        return new P90BorderView(courseId, totalStudents, cutSize, borderStudentIds);
    }

    public List<UUID> computeP90BorderStudentIds(List<CourseStudentWalletEntity> sorted, int cutSize) {
        int total = sorted.size();
        if (total == 0) {
            return List.of();
        }
        int startPos;
        int endPos;
        if (total >= MIN_STUDENTS_FOR_PERCENTILES) {
            startPos = Math.max(1, cutSize - 1);
            endPos = Math.min(total, cutSize + 2);
        } else {
            startPos = 1;
            endPos = Math.min(2, total);
        }
        List<UUID> ids = new ArrayList<>();
        for (int pos = startPos; pos <= endPos; pos++) {
            ids.add(sorted.get(pos - 1).getStudentUserId());
        }
        return ids;
    }

    @Transactional(readOnly = true)
    public CourseRankingView getCourseRanking(UUID courseId, AuthenticatedUser actor) {
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));

        List<CourseStudentWalletEntity> sorted = new ArrayList<>(walletRepository.findByCourseId(courseId));
        boolean studentEnrolled = sorted.stream().anyMatch(w -> w.getStudentUserId().equals(actor.userId()));
        if (actor.role() == Role.PROFESOR && !actor.userId().equals(config.getProfessorId())) {
            throw DomainException.forbidden("RANKING_ACCESS_FORBIDDEN", "Solo el profesor titular puede ver este ranking.");
        }
        if (actor.role() == Role.ALUMNO && !studentEnrolled) {
            throw DomainException.forbidden("RANKING_ACCESS_FORBIDDEN", "No estas matriculado en este curso.");
        }

        sorted.sort(RANKING_COMPARATOR);

        int totalStudents = sorted.size();
        boolean percentilesActive = totalStudents >= MIN_STUDENTS_FOR_PERCENTILES;
        int cutSize = computeCutSize(totalStudents, percentilesActive);

        List<Integer> thresholds = levelCalculatorService.resolveThresholds(config);
        Set<UUID> mandatoryIds = mandatoryChallengeRepository.findByCourseId(courseId).stream()
                .map(CourseMandatoryChallengeEntity::getChallengeId)
                .collect(Collectors.toSet());
        int totalMandatoryCount = mandatoryIds.size();

        Map<UUID, Set<UUID>> completedByStudent = new HashMap<>();
        for (StudentCompletedChallengeEntity item : completedChallengeRepository.findByCourseId(courseId)) {
            completedByStudent.computeIfAbsent(item.getStudentUserId(), k -> new HashSet<>()).add(item.getChallengeId());
        }

        boolean maskForStudent = actor.role() == Role.ALUMNO;
        List<RankingEntryView> entries = new ArrayList<>(totalStudents);
        RankingEntryView myRow = null;

        for (int i = 0; i < totalStudents; i++) {
            CourseStudentWalletEntity w = sorted.get(i);
            int position = i + 1;
            String zone = computeZone(position, totalStudents, percentilesActive, cutSize);
            LevelProgress progress = levelCalculatorService.calculateLevel(w.getTotalXp(), thresholds);

            Set<UUID> completedIds = completedByStudent.getOrDefault(w.getStudentUserId(), Set.of());
            int completedMandatoryCount = (int) completedIds.stream().filter(mandatoryIds::contains).count();

            boolean promotionCandidate = percentilesActive
                    && position <= cutSize
                    && w.getHistoricalLivesLost() == 0
                    && totalMandatoryCount > 0
                    && completedMandatoryCount == totalMandatoryCount;

            boolean isCurrentUser = w.getStudentUserId().equals(actor.userId());
            UUID exposedUserId;
            String exposedLegajo;
            String exposedEmail;
            boolean masked;

            if (!maskForStudent) {
                exposedUserId = w.getStudentUserId();
                exposedLegajo = w.getLegajo();
                exposedEmail = w.getEmail();
                masked = false;
            } else if (isCurrentUser) {
                exposedUserId = w.getStudentUserId();
                exposedLegajo = w.getLegajo();
                exposedEmail = w.getEmail();
                masked = false;
            } else if (position <= VISIBLE_BOUNDARY_ROWS || position > totalStudents - VISIBLE_BOUNDARY_ROWS) {
                exposedUserId = null;
                exposedLegajo = w.getLegajo();
                exposedEmail = null;
                masked = false;
            } else {
                exposedUserId = null;
                exposedLegajo = null;
                exposedEmail = null;
                masked = true;
            }

            RankingEntryView view = new RankingEntryView(
                    position,
                    exposedUserId,
                    exposedLegajo,
                    exposedEmail,
                    isCurrentUser,
                    masked,
                    w.getTotalXp(),
                    progress.level(),
                    w.getBadgesCount(),
                    w.getHistoricalLivesLost(),
                    w.getCompletedChallengesCount(),
                    completedMandatoryCount,
                    totalMandatoryCount,
                    zone,
                    promotionCandidate
            );
            entries.add(view);
            if (isCurrentUser) {
                myRow = view;
            }
        }

        return new CourseRankingView(
                courseId,
                totalStudents,
                percentilesActive,
                cutSize,
                totalMandatoryCount,
                thresholds,
                myRow,
                entries
        );
    }

    private int computeCutSize(int totalStudents, boolean percentilesActive) {
        return percentilesActive ? (int) Math.ceil(totalStudents * 0.10) : 0;
    }

    private String computeZone(int position, int totalStudents, boolean percentilesActive, int cutSize) {
        if (!percentilesActive) {
            return "NEUTRAL";
        }
        if (position <= cutSize) {
            return "P90";
        }
        if (position > totalStudents - cutSize) {
            return "P10";
        }
        return "NEUTRAL";
    }

    public record RankingEntryView(
            int position,
            UUID studentUserId,
            String legajo,
            String email,
            boolean currentUser,
            boolean masked,
            int totalXp,
            int level,
            int badgesCount,
            int historicalLivesLost,
            int completedChallengesCount,
            int completedMandatoryCount,
            int totalMandatoryCount,
            String zone,
            boolean promotionCandidate
    ) {
    }

    public record CourseRankingView(
            UUID courseId,
            int totalStudents,
            boolean percentilesActive,
            int cutSize,
            int totalMandatoryCount,
            List<Integer> levelThresholds,
            RankingEntryView myRow,
            List<RankingEntryView> entries
    ) {
    }

    public record P90BorderView(
            UUID courseId,
            int totalStudents,
            int cutSize,
            List<UUID> borderStudentIds
    ) {
    }
}
