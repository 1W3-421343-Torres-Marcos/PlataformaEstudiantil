package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.BadgeDefinitionEntity;
import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.StudentCourseBadgeEntity;
import com.codepath.gamification.domain.repository.BadgeDefinitionRepository;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.StudentCourseBadgeRepository;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Insignias cosmeticas destacables por curso (RF-REC-05): alimentan desempate de ranking
 * y publican badge.awarded hacia ms-academic.
 */
@Service
public class BadgeService {

    public static final int MAX_FEATURED_BADGES = 3;

    private final BadgeDefinitionRepository definitionRepository;
    private final StudentCourseBadgeRepository badgeRepository;
    private final CourseStudentWalletRepository walletRepository;
    private final CourseGamificationConfigRepository courseConfigRepository;
    private final RankingService rankingService;
    private final GamificationEventPublisher eventPublisher;
    private final Clock clock;

    public BadgeService(
            BadgeDefinitionRepository definitionRepository,
            StudentCourseBadgeRepository badgeRepository,
            CourseStudentWalletRepository walletRepository,
            CourseGamificationConfigRepository courseConfigRepository,
            RankingService rankingService,
            GamificationEventPublisher eventPublisher,
            Clock clock
    ) {
        this.definitionRepository = definitionRepository;
        this.badgeRepository = badgeRepository;
        this.walletRepository = walletRepository;
        this.courseConfigRepository = courseConfigRepository;
        this.rankingService = rankingService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public boolean awardBadgeIdempotent(
            UUID courseId,
            UUID studentUserId,
            String badgeCode,
            UUID awardedBy,
            Instant now
    ) {
        String code = badgeCode != null ? badgeCode.trim().toUpperCase() : "";
        BadgeDefinitionEntity def = definitionRepository.findById(code).orElse(null);
        if (def == null || !def.isActive()) {
            return false;
        }
        if (badgeRepository.existsByCourseIdAndStudentUserIdAndBadgeCode(courseId, studentUserId, code)) {
            return false;
        }
        badgeRepository.save(StudentCourseBadgeEntity.create(courseId, studentUserId, code, awardedBy, now));
        walletRepository.findByCourseIdAndStudentUserIdForUpdate(courseId, studentUserId).ifPresent(wallet -> {
            wallet.incrementBadgesCount(now);
            walletRepository.saveAndFlush(wallet);
        });
        eventPublisher.publishBadgeAwarded(courseId, studentUserId, def.getCode(), def.getName());
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
        return true;
    }

    @Transactional
    public StudentBadgeView awardByTeacher(UUID courseId, UUID studentUserId, String badgeCode, AuthenticatedUser actor) {
        CourseGamificationConfigEntity cfg = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if ("ARCHIVED".equalsIgnoreCase(cfg.getCourseStatus())) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso esta archivado.");
        }
        if (actor.role() == Role.ALUMNO || (actor.role() == Role.PROFESOR && !actor.userId().equals(cfg.getProfessorId()))) {
            throw DomainException.forbidden("BADGE_AWARD_FORBIDDEN", "Solo PROFESOR titular o ADMIN pueden otorgar insignias.");
        }
        String normCode = badgeCode.trim().toUpperCase();
        BadgeDefinitionEntity def = definitionRepository.findById(normCode)
                .filter(BadgeDefinitionEntity::isActive)
                .orElseThrow(() -> DomainException.notFound("BADGE_NOT_FOUND", "Insignia no encontrada."));
        if (!walletRepository.findByCourseIdAndStudentUserId(courseId, studentUserId).isPresent()) {
            throw DomainException.notFound("WALLET_NOT_FOUND", "El alumno no tiene billetera en este curso.");
        }
        awardBadgeIdempotent(courseId, studentUserId, normCode, actor.userId(), clock.instant());
        StudentCourseBadgeEntity badge = badgeRepository
                .findByCourseIdAndStudentUserIdAndBadgeCode(courseId, studentUserId, normCode)
                .orElseThrow();
        return StudentBadgeView.from(badge, def);
    }

    @Transactional
    public StudentBadgeView setFeatured(UUID courseId, String badgeCode, boolean featured, AuthenticatedUser actor) {
        String normCode = badgeCode.trim().toUpperCase();
        StudentCourseBadgeEntity badge = badgeRepository
                .findByCourseIdAndStudentUserIdAndBadgeCode(courseId, actor.userId(), normCode)
                .orElseThrow(() -> DomainException.notFound("BADGE_NOT_FOUND", "No posees esa insignia en este curso."));
        if (featured && !badge.isFeatured()) {
            long count = badgeRepository.countByCourseIdAndStudentUserIdAndFeaturedTrue(courseId, actor.userId());
            if (count >= MAX_FEATURED_BADGES) {
                throw DomainException.conflict("MAX_FEATURED_BADGES_REACHED",
                        "Solo puedes destacar hasta " + MAX_FEATURED_BADGES + " insignias por curso.");
            }
        }
        badge.setFeatured(featured);
        badgeRepository.save(badge);
        BadgeDefinitionEntity def = definitionRepository.findById(normCode).orElse(null);
        return StudentBadgeView.from(badge, def);
    }

    @Transactional(readOnly = true)
    public List<StudentBadgeView> listStudentBadges(UUID courseId, UUID targetStudentId, AuthenticatedUser actor) {
        UUID studentId = targetStudentId != null ? targetStudentId : actor.userId();
        if (!studentId.equals(actor.userId()) && actor.role() == Role.ALUMNO) {
            throw DomainException.forbidden("BADGE_ACCESS_FORBIDDEN", "No puedes ver insignias privadas de otro alumno.");
        }
        Map<String, BadgeDefinitionEntity> defs = definitionRepository.findByActiveTrueOrderByCodeAsc().stream()
                .collect(Collectors.toMap(BadgeDefinitionEntity::getCode, Function.identity()));
        return badgeRepository.findByCourseIdAndStudentUserIdOrderByAwardedAtDesc(courseId, studentId).stream()
                .map(b -> StudentBadgeView.from(b, defs.get(b.getBadgeCode())))
                .toList();
    }

    public record StudentBadgeView(
            UUID id,
            UUID courseId,
            UUID studentUserId,
            String code,
            String name,
            String description,
            String iconKey,
            String category,
            boolean featured,
            Instant awardedAt
    ) {
        public static StudentBadgeView from(StudentCourseBadgeEntity b, BadgeDefinitionEntity def) {
            return new StudentBadgeView(
                    b.getId(),
                    b.getCourseId(),
                    b.getStudentUserId(),
                    b.getBadgeCode(),
                    def != null ? def.getName() : b.getBadgeCode(),
                    def != null ? def.getDescription() : "",
                    def != null ? def.getIconKey() : "award",
                    def != null ? def.getCategory() : "GENERAL",
                    b.isFeatured(),
                    b.getAwardedAt()
            );
        }
    }
}
