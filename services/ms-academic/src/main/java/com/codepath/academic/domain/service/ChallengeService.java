package com.codepath.academic.domain.service;

import com.codepath.academic.domain.model.ChallengeCategory;
import com.codepath.academic.domain.model.ChallengeDifficulty;
import com.codepath.academic.domain.model.ChallengeEntity;
import com.codepath.academic.domain.repository.ChallengeRepository;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Banco reutilizable de desafios teoricos y practicos con validacion de reintentos 0..PAR-13 (RF-DES-01..08).
 */
@Service
public class ChallengeService {

    private static final Set<String> THEORETICAL_SUBTYPES = Set.of(
            "OPEN_RESPONSE",
            "MULTIPLE_CHOICE",
            "TRUE_FALSE",
            "MATCHING",
            "ORDERING",
            "CONVERSATION",
            "DEBATE"
    );

    private static final Set<String> PRACTICAL_SUBTYPES = Set.of(
            "ALGORITHMS",
            "REFACTORING",
            "HACKATHON",
            "ARCHITECTURE",
            "BLOCK_COMPLETION",
            "FIND_THE_BUG",
            "CODE_REVIEW"
    );

    private final ChallengeRepository challengeRepository;
    private final ParameterCacheReader parameterCacheReader;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ChallengeService(
            ChallengeRepository challengeRepository,
            ParameterCacheReader parameterCacheReader,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.challengeRepository = challengeRepository;
        this.parameterCacheReader = parameterCacheReader;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ChallengeView> listChallenges() {
        return challengeRepository.findByActiveTrueOrderByCreatedAtDesc().stream()
                .map(ChallengeView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ChallengeView getChallenge(UUID challengeId) {
        ChallengeEntity entity = challengeRepository.findByIdAndActiveTrue(challengeId)
                .orElseThrow(() -> DomainException.notFound("CHALLENGE_NOT_FOUND", "Desafio no encontrado."));
        return ChallengeView.from(entity);
    }

    @Transactional
    public ChallengeView createChallenge(AuthenticatedUser actor, CreateChallengeCommand command) {
        requireAuthorRole(actor);
        String subtype = command.subtype().trim().toUpperCase();
        validateSubtype(command.category(), subtype);

        int maxRetries = command.maxRetries() != null ? command.maxRetries() : 0;
        validateMaxRetries(maxRetries);

        if (command.category() == ChallengeCategory.PRACTICAL && command.languageId() == null) {
            throw DomainException.badRequest("LANGUAGE_ID_REQUIRED", "Los desafios practicos requieren languageId de Judge0.");
        }

        JsonNode theoreticalConfig = command.theoreticalConfig() != null
                ? command.theoreticalConfig()
                : objectMapper.createObjectNode();
        JsonNode testCases = command.testCases() != null
                ? command.testCases()
                : objectMapper.createArrayNode();

        ChallengeEntity saved = challengeRepository.save(ChallengeEntity.create(
                actor.userId(),
                command.title(),
                command.statementMd(),
                command.category(),
                subtype,
                command.difficulty(),
                command.mandatory(),
                maxRetries,
                command.languageId(),
                command.starterCode(),
                theoreticalConfig,
                testCases,
                command.lifeRecoveryPool(),
                clock.instant()
        ));
        return ChallengeView.from(saved);
    }

    @Transactional
    public ChallengeView updateChallenge(UUID challengeId, AuthenticatedUser actor, UpdateChallengeCommand command) {
        requireAuthorRole(actor);
        ChallengeEntity entity = challengeRepository.findByIdAndActiveTrue(challengeId)
                .orElseThrow(() -> DomainException.notFound("CHALLENGE_NOT_FOUND", "Desafio no encontrado."));

        int maxRetries = command.maxRetries() != null ? command.maxRetries() : 0;
        validateMaxRetries(maxRetries);

        entity.update(
                command.title(),
                command.statementMd(),
                command.difficulty(),
                command.mandatory(),
                maxRetries,
                command.languageId(),
                command.starterCode(),
                command.theoreticalConfig() != null ? command.theoreticalConfig() : entity.getTheoreticalConfig(),
                command.testCases() != null ? command.testCases() : entity.getTestCases(),
                command.lifeRecoveryPool()
        );
        return ChallengeView.from(challengeRepository.save(entity));
    }

    @Transactional
    public void deactivateChallenge(UUID challengeId, AuthenticatedUser actor) {
        requireAuthorRole(actor);
        ChallengeEntity entity = challengeRepository.findByIdAndActiveTrue(challengeId)
                .orElseThrow(() -> DomainException.notFound("CHALLENGE_NOT_FOUND", "Desafio no encontrado."));
        entity.deactivate(clock.instant());
        challengeRepository.save(entity);
    }

    private void validateMaxRetries(int maxRetries) {
        int par13Max = parameterCacheReader.getPar13MaxRetries();
        if (maxRetries < 0 || maxRetries > par13Max) {
            throw DomainException.badRequest("MAX_RETRIES_EXCEEDS_PAR13",
                    "maxRetries debe estar entre 0 y PAR-13 (" + par13Max + ").");
        }
    }

    private void validateSubtype(ChallengeCategory category, String subtype) {
        Set<String> allowed = category == ChallengeCategory.THEORETICAL ? THEORETICAL_SUBTYPES : PRACTICAL_SUBTYPES;
        if (!allowed.contains(subtype)) {
            throw DomainException.badRequest("INVALID_CHALLENGE_SUBTYPE",
                    "Subtipo '" + subtype + "' no es valido para categoria " + category + ".");
        }
    }

    private void requireAuthorRole(AuthenticatedUser actor) {
        if (actor.role() != Role.ADMIN && actor.role() != Role.PROFESOR) {
            throw DomainException.forbidden("CHALLENGE_AUTHORING_FORBIDDEN", "Solo ADMIN o PROFESOR pueden gestionar desafios.");
        }
    }

    public record CreateChallengeCommand(
            String title,
            String statementMd,
            ChallengeCategory category,
            String subtype,
            ChallengeDifficulty difficulty,
            boolean mandatory,
            Integer maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool
    ) {
    }

    public record UpdateChallengeCommand(
            String title,
            String statementMd,
            ChallengeDifficulty difficulty,
            boolean mandatory,
            Integer maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool
    ) {
    }

    public record ChallengeView(
            UUID id,
            UUID authorUserId,
            String title,
            String statementMd,
            ChallengeCategory category,
            String subtype,
            ChallengeDifficulty difficulty,
            boolean mandatory,
            int maxRetries,
            Integer languageId,
            String starterCode,
            JsonNode theoreticalConfig,
            JsonNode testCases,
            boolean lifeRecoveryPool
    ) {
        public static ChallengeView from(ChallengeEntity entity) {
            return new ChallengeView(
                    entity.getId(),
                    entity.getAuthorUserId(),
                    entity.getTitle(),
                    entity.getStatementMd(),
                    entity.getCategory(),
                    entity.getSubtype(),
                    entity.getDifficulty(),
                    entity.isMandatory(),
                    entity.getMaxRetries(),
                    entity.getLanguageId(),
                    entity.getStarterCode(),
                    entity.getTheoreticalConfig(),
                    entity.getTestCases(),
                    entity.isLifeRecoveryPool()
            );
        }
    }
}
