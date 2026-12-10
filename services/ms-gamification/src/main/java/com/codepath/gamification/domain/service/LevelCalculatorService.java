package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Calculo de niveles cosmeticos (hasta 10 niveles, PAR-09 o curva personalizada por curso) sin resetear total_xp (RF-NIV-01..05).
 */
@Service
public class LevelCalculatorService {

    public static final int MAX_LEVELS = 10;

    private final CourseGamificationConfigRepository courseConfigRepository;
    private final ParameterCacheReader parameterCacheReader;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public LevelCalculatorService(
            CourseGamificationConfigRepository courseConfigRepository,
            ParameterCacheReader parameterCacheReader,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.courseConfigRepository = courseConfigRepository;
        this.parameterCacheReader = parameterCacheReader;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public List<Integer> resolveThresholds(CourseGamificationConfigEntity config) {
        if (config != null && config.getCustomLevelThresholdsJson() != null && config.getCustomLevelThresholdsJson().isArray()) {
            List<Integer> custom = new ArrayList<>();
            for (JsonNode item : config.getCustomLevelThresholdsJson()) {
                if (item.isIntegralNumber()) {
                    custom.add(Math.max(0, item.asInt()));
                }
            }
            if (!custom.isEmpty()) {
                return custom.size() > MAX_LEVELS ? List.copyOf(custom.subList(0, MAX_LEVELS)) : List.copyOf(custom);
            }
        }
        List<Integer> par09 = parameterCacheReader.getPar09LevelThresholds();
        if (par09 == null || par09.isEmpty()) {
            return List.of(0);
        }
        return par09.size() > MAX_LEVELS ? List.copyOf(par09.subList(0, MAX_LEVELS)) : List.copyOf(par09);
    }

    public LevelProgress calculateLevel(int totalXp, List<Integer> thresholds) {
        List<Integer> curve = (thresholds == null || thresholds.isEmpty()) ? List.of(0) : thresholds;
        int safeXp = Math.max(0, totalXp);
        int levelIndex = 0;
        for (int i = 0; i < curve.size(); i++) {
            if (safeXp >= curve.get(i)) {
                levelIndex = i;
            } else {
                break;
            }
        }
        int level = levelIndex + 1;
        int maxLevel = curve.size();
        int currentMinXp = curve.get(levelIndex);
        if (levelIndex + 1 < curve.size()) {
            int nextMinXp = curve.get(levelIndex + 1);
            int xpToNext = Math.max(0, nextMinXp - safeXp);
            int span = Math.max(1, nextMinXp - currentMinXp);
            int pct = Math.min(100, Math.max(0, (int) Math.round(((safeXp - currentMinXp) * 100.0) / span)));
            return new LevelProgress(level, maxLevel, currentMinXp, nextMinXp, xpToNext, pct);
        }
        return new LevelProgress(level, maxLevel, currentMinXp, null, 0, 100);
    }

    @Transactional(readOnly = true)
    public CourseLevelsView getCourseLevels(UUID courseId) {
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId).orElse(null);
        boolean isCustom = config != null
                && config.getCustomLevelThresholdsJson() != null
                && config.getCustomLevelThresholdsJson().isArray()
                && !config.getCustomLevelThresholdsJson().isEmpty();
        return new CourseLevelsView(courseId, resolveThresholds(config), isCustom);
    }

    @Transactional
    public CourseLevelsView updateCourseLevels(UUID courseId, List<Integer> thresholds, AuthenticatedUser actor) {
        if (actor.role() == Role.ALUMNO) {
            throw DomainException.forbidden("COURSE_LEVELS_FORBIDDEN", "Solo ADMIN o PROFESOR titular pueden configurar niveles.");
        }
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (actor.role() == Role.PROFESOR && !actor.userId().equals(config.getProfessorId())) {
            throw DomainException.forbidden("COURSE_LEVELS_FORBIDDEN", "Solo el profesor titular o ADMIN pueden configurar niveles.");
        }
        if ("ARCHIVED".equalsIgnoreCase(config.getCourseStatus())) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso esta archivado y no admite cambios en niveles.");
        }

        validateThresholds(thresholds);
        List<Integer> normalized = List.copyOf(thresholds);
        config.updateCustomLevelThresholds(objectMapper.valueToTree(normalized), clock.instant());
        courseConfigRepository.save(config);
        return new CourseLevelsView(courseId, normalized, true);
    }

    private void validateThresholds(List<Integer> thresholds) {
        if (thresholds == null || thresholds.isEmpty() || thresholds.size() > MAX_LEVELS) {
            throw DomainException.badRequest("INVALID_LEVEL_THRESHOLDS",
                    "Debe definir entre 1 y " + MAX_LEVELS + " umbrales de XP.");
        }
        for (int i = 0; i < thresholds.size(); i++) {
            Integer current = thresholds.get(i);
            if (current == null || current < 0) {
                throw DomainException.badRequest("INVALID_LEVEL_THRESHOLDS",
                        "Todos los umbrales de XP deben ser enteros no negativos.");
            }
            if (i > 0 && current <= thresholds.get(i - 1)) {
                throw DomainException.badRequest("INVALID_LEVEL_THRESHOLDS",
                        "Los umbrales de nivel deben ser estrictamente ascendentes.");
            }
        }
    }

    public record LevelProgress(
            int level,
            int maxLevel,
            int currentLevelMinXp,
            Integer nextLevelMinXp,
            int xpToNextLevel,
            int progressPercent
    ) {
    }

    public record CourseLevelsView(
            UUID courseId,
            List<Integer> thresholds,
            boolean custom
    ) {
    }
}
