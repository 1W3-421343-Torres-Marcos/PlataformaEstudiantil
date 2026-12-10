package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.UserPreferenceEntity;
import com.codepath.iam.domain.repository.UserPreferenceRepository;
import com.codepath.iam.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * Preferencias de idioma y tema persistidas en db_iam (RF-CFG-03, RF-NFR-07).
 */
@Service
public class UserPreferenceService {

    private static final Set<String> SUPPORTED_LANGUAGES = Set.of("es");
    private static final Set<String> SUPPORTED_THEMES = Set.of("dark", "light");

    private final UserPreferenceRepository preferenceRepository;
    private final AuditService auditService;
    private final Clock clock;

    public UserPreferenceService(
            UserPreferenceRepository preferenceRepository,
            AuditService auditService,
            Clock clock
    ) {
        this.preferenceRepository = preferenceRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserPreferenceView getPreferences(AuthenticatedUser actor) {
        return preferenceRepository.findById(actor.userId())
                .map(UserPreferenceView::from)
                .orElseGet(() -> new UserPreferenceView("es", "dark", null));
    }

    @Transactional
    public UserPreferenceView updatePreferences(AuthenticatedUser actor, String rawLanguage, String rawTheme) {
        String language = rawLanguage.trim().toLowerCase();
        String theme = rawTheme.trim().toLowerCase();

        if (!SUPPORTED_LANGUAGES.contains(language)) {
            throw DomainException.badRequest("UNSUPPORTED_LANGUAGE", "Idioma no soportado en el MVP (disponible: es).");
        }
        if (!SUPPORTED_THEMES.contains(theme)) {
            throw DomainException.badRequest("UNSUPPORTED_THEME", "Tema no soportado (disponible: dark, light).");
        }

        Instant now = clock.instant();
        UserPreferenceEntity entity = preferenceRepository.findById(actor.userId())
                .map(existing -> {
                    existing.update(language, theme, now);
                    return existing;
                })
                .orElseGet(() -> UserPreferenceEntity.create(actor.userId(), language, theme, now));
        preferenceRepository.save(entity);

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "USER_PREFERENCES_UPDATED",
                "USER_PREFERENCE",
                actor.userId().toString(),
                Map.of("language", language, "theme", theme)
        );

        return UserPreferenceView.from(entity);
    }

    public record UserPreferenceView(String language, String theme, Instant updatedAt) {
        public static UserPreferenceView from(UserPreferenceEntity entity) {
            return new UserPreferenceView(entity.getLanguage(), entity.getTheme(), entity.getUpdatedAt());
        }
    }
}
