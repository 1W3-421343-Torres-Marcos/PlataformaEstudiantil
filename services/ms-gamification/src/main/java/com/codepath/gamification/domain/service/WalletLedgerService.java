package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.model.CourseMandatoryChallengeEntity;
import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.ProcessedEventEntity;
import com.codepath.gamification.domain.model.StudentCompletedChallengeEntity;
import com.codepath.gamification.domain.model.SubmissionAiAdjustmentEntity;
import com.codepath.gamification.domain.model.WalletLedgerEntity;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.domain.repository.CourseMandatoryChallengeRepository;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.ProcessedEventRepository;
import com.codepath.gamification.domain.repository.StudentCompletedChallengeRepository;
import com.codepath.gamification.domain.repository.StudentCourseEquipmentRepository;
import com.codepath.gamification.domain.repository.SubmissionAiAdjustmentRepository;
import com.codepath.gamification.domain.repository.WalletLedgerRepository;
import com.codepath.gamification.domain.service.LevelCalculatorService.LevelProgress;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader.LivesConfig;
import com.codepath.gamification.messaging.EventEnvelope;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ledger inmutable aislado por (user_id, course_id) con consumo idempotente por event_id (RF-REC-01..03).
 */
@Service
public class WalletLedgerService {

    private static final Logger log = LoggerFactory.getLogger(WalletLedgerService.class);

    private final ProcessedEventRepository processedEventRepository;
    private final CourseGamificationConfigRepository courseConfigRepository;
    private final CourseMandatoryChallengeRepository mandatoryChallengeRepository;
    private final CourseStudentWalletRepository walletRepository;
    private final WalletLedgerRepository ledgerRepository;
    private final StudentCompletedChallengeRepository completedChallengeRepository;
    private final StudentCourseEquipmentRepository equipmentRepository;
    private final SubmissionAiAdjustmentRepository submissionAiAdjustmentRepository;
    private final BadgeService badgeService;
    private final ParameterCacheReader parameterCacheReader;
    private final LevelCalculatorService levelCalculatorService;
    private final RankingService rankingService;
    private final GamificationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public WalletLedgerService(
            ProcessedEventRepository processedEventRepository,
            CourseGamificationConfigRepository courseConfigRepository,
            CourseMandatoryChallengeRepository mandatoryChallengeRepository,
            CourseStudentWalletRepository walletRepository,
            WalletLedgerRepository ledgerRepository,
            StudentCompletedChallengeRepository completedChallengeRepository,
            StudentCourseEquipmentRepository equipmentRepository,
            SubmissionAiAdjustmentRepository submissionAiAdjustmentRepository,
            BadgeService badgeService,
            ParameterCacheReader parameterCacheReader,
            LevelCalculatorService levelCalculatorService,
            RankingService rankingService,
            GamificationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.processedEventRepository = processedEventRepository;
        this.courseConfigRepository = courseConfigRepository;
        this.mandatoryChallengeRepository = mandatoryChallengeRepository;
        this.walletRepository = walletRepository;
        this.ledgerRepository = ledgerRepository;
        this.completedChallengeRepository = completedChallengeRepository;
        this.equipmentRepository = equipmentRepository;
        this.submissionAiAdjustmentRepository = submissionAiAdjustmentRepository;
        this.badgeService = badgeService;
        this.parameterCacheReader = parameterCacheReader;
        this.levelCalculatorService = levelCalculatorService;
        this.rankingService = rankingService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public boolean handleEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null || envelope.event_type() == null) {
            return false;
        }
        if (processedEventRepository.existsById(envelope.event_id())) {
            log.info("Evento duplicado ignorado por idempotencia eventId={} type={}",
                    envelope.event_id(), envelope.event_type());
            return false;
        }
        Instant now = clock.instant();
        processedEventRepository.save(ProcessedEventEntity.of(envelope.event_id(), envelope.event_type(), now));

        Map<String, Object> payload = envelope.payload();
        if (payload == null) {
            return true;
        }

        switch (envelope.event_type()) {
            case "config.parameter.updated" -> handleConfigUpdated(payload);
            case "course.created" -> handleCourseCreated(payload, now);
            case "course.activated" -> handleCourseStatusUpdate(payload, "ACTIVE", now);
            case "course.archived" -> handleCourseStatusUpdate(payload, "ARCHIVED", now);
            case "course.roadmap.mandatory_updated" -> handleRoadmapMandatoryUpdated(payload, now);
            case "course.enrollment.validated", "course.enrollment.exception_granted" ->
                    handleStudentEnrolled(payload, now);
            case "challenge.completed" -> handleChallengeCompleted(envelope.event_id(), payload, now);
            case "challenge.failed" -> handleChallengeFailed(envelope.event_id(), payload, now);
            case "life_recovery.completed" -> handleLifeRecoveryCompleted(envelope.event_id(), payload, now);
            case "ai.evaluation.completed" -> handleAiEvaluationCompleted(envelope.event_id(), payload, now);
            case "ai.appeal.overridden" -> handleAiAppealOverridden(envelope.event_id(), payload, now);
            case "survey.completed" -> handleSurveyCompleted(payload, now);
            case "guided_tour.completed" -> handleGuidedTourCompleted(envelope.event_id(), payload, now);
            default -> log.debug("Evento ignorado por WalletLedgerService type={}", envelope.event_type());
        }
        return true;
    }

    @Transactional(readOnly = true)
    public WalletView getWallet(UUID courseId, UUID targetStudentId, AuthenticatedUser actor) {
        UUID resolvedStudentId = resolveAuthorizedStudentId(courseId, targetStudentId, actor);
        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, resolvedStudentId)
                .orElseThrow(() -> DomainException.notFound("WALLET_NOT_FOUND",
                        "No existe billetera registrada para este usuario en el curso."));
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId).orElse(null);
        LevelProgress progress = levelCalculatorService.calculateLevel(
                wallet.getTotalXp(),
                levelCalculatorService.resolveThresholds(config)
        );
        return WalletView.from(wallet, progress);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryView> listLedger(UUID courseId, UUID targetStudentId, AuthenticatedUser actor) {
        UUID resolvedStudentId = resolveAuthorizedStudentId(courseId, targetStudentId, actor);
        return ledgerRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, resolvedStudentId)
                .stream()
                .map(LedgerEntryView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WalletView> listMyWallets(AuthenticatedUser actor) {
        List<CourseStudentWalletEntity> wallets = walletRepository.findByStudentUserIdOrderByUpdatedAtDesc(actor.userId());
        if (wallets.isEmpty()) {
            return List.of();
        }
        Set<UUID> courseIds = wallets.stream().map(CourseStudentWalletEntity::getCourseId).collect(java.util.stream.Collectors.toSet());
        Map<UUID, CourseGamificationConfigEntity> configsById = new java.util.HashMap<>();
        courseConfigRepository.findAllById(courseIds).forEach(c -> configsById.put(c.getCourseId(), c));
        return wallets.stream()
                .map(w -> WalletView.from(w, levelCalculatorService.calculateLevel(
                        w.getTotalXp(),
                        levelCalculatorService.resolveThresholds(configsById.get(w.getCourseId()))
                )))
                .toList();
    }

    private UUID resolveAuthorizedStudentId(UUID courseId, UUID requestedStudentId, AuthenticatedUser actor) {
        if (requestedStudentId == null || requestedStudentId.equals(actor.userId())) {
            return actor.userId();
        }
        if (actor.role() == Role.ADMIN) {
            return requestedStudentId;
        }
        if (actor.role() == Role.PROFESOR) {
            CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId).orElse(null);
            if (config != null && actor.userId().equals(config.getProfessorId())) {
                return requestedStudentId;
            }
        }
        throw DomainException.forbidden("WALLET_ACCESS_FORBIDDEN", "No puedes consultar la billetera de otro alumno.");
    }

    private void handleConfigUpdated(Map<String, Object> payload) {
        if (payload.get("parameter_code") == null || payload.get("new_value") == null) {
            return;
        }
        String code = String.valueOf(payload.get("parameter_code")).trim().toUpperCase();
        String newValue = String.valueOf(payload.get("new_value"));
        parameterCacheReader.putParameterValue(code, newValue);
    }

    private void handleCourseCreated(Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        UUID professorId = readUuid(payload.get("professor_id"));
        String title = payload.get("title") != null ? String.valueOf(payload.get("title")) : "";
        String status = payload.get("status") != null ? String.valueOf(payload.get("status")) : "DRAFT";

        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId)
                .orElseGet(() -> CourseGamificationConfigEntity.createStub(courseId, now));
        config.applyCourseDetails(professorId, title, status, now);
        courseConfigRepository.save(config);
    }

    private void handleCourseStatusUpdate(Map<String, Object> payload, String status, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        CourseGamificationConfigEntity config = courseConfigRepository.findById(courseId)
                .orElseGet(() -> CourseGamificationConfigEntity.createStub(courseId, now));
        config.updateStatus(status, now);
        courseConfigRepository.save(config);
    }

    private void handleRoadmapMandatoryUpdated(Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        if (courseId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);
        mandatoryChallengeRepository.deleteByCourseId(courseId);

        Object rawIds = payload.get("mandatory_challenge_ids");
        if (rawIds instanceof Collection<?> collection) {
            Set<UUID> uniqueIds = new LinkedHashSet<>();
            for (Object item : collection) {
                UUID id = readUuid(item);
                if (id != null) {
                    uniqueIds.add(id);
                }
            }
            for (UUID challengeId : uniqueIds) {
                mandatoryChallengeRepository.save(CourseMandatoryChallengeEntity.of(courseId, challengeId));
            }
        }
    }

    private void handleStudentEnrolled(Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        if (courseId == null || studentUserId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);
        String legajo = payload.get("legajo") != null ? String.valueOf(payload.get("legajo")) : null;
        String email = payload.get("email") != null ? String.valueOf(payload.get("email")) : null;

        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, legajo, email, now);
        wallet.enrichIdentity(legajo, email, now);
        walletRepository.saveAndFlush(wallet);
        if (wallet.getFinalAcademicStatus() == null) {
            courseConfigRepository.findById(courseId).ifPresent(cfg -> {
                if (cfg.isGradesConfirmed()) {
                    cfg.invalidateGradesConfirmation(now);
                    courseConfigRepository.save(cfg);
                }
            });
        }
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
    }

    private void handleChallengeCompleted(UUID eventId, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        UUID challengeId = readUuid(payload.get("challenge_id"));
        UUID submissionId = readUuid(payload.get("submission_id"));
        if (courseId == null || studentUserId == null || challengeId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);

        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);

        if (completedChallengeRepository.existsByCourseIdAndStudentUserIdAndChallengeId(courseId, studentUserId, challengeId)) {
            log.info("Anti-farming: desafio ya acreditado previamente courseId={} userId={} challengeId={}",
                    courseId, studentUserId, challengeId);
            if (submissionId != null) {
                SubmissionAiAdjustmentEntity adj = submissionAiAdjustmentRepository.findById(submissionId)
                        .orElseGet(() -> SubmissionAiAdjustmentEntity.create(
                                submissionId, courseId, studentUserId, challengeId, now));
                adj.markBaseCompleted(challengeId, 0, now);
                adj.markApplied(0.0, 0, adj.getModelId(), adj.getModelVersion(), adj.getRubricVersion(), now);
                submissionAiAdjustmentRepository.save(adj);
            }
            return;
        }
        completedChallengeRepository.save(StudentCompletedChallengeEntity.record(courseId, studentUserId, challengeId, now));

        String difficulty = payload.get("difficulty") != null
                ? String.valueOf(payload.get("difficulty")).trim().toUpperCase()
                : "BASICO";
        boolean mandatory = Boolean.TRUE.equals(payload.get("mandatory"));
        boolean llmGenerated = Boolean.TRUE.equals(payload.get("is_llm_generated"));
        int attemptNumber = readInt(payload.get("attempt_number"), 1);
        int maxRetries = readInt(payload.get("max_retries"), 0);

        int xpDelta;
        int coinsDelta;
        int appliedPar04Pct = 0;
        String entryType;

        if (llmGenerated) {
            xpDelta = parameterCacheReader.getPar02LlmXp(difficulty);
            coinsDelta = 0;
            entryType = "LLM_CHALLENGE_COMPLETED";
        } else {
            int baseXp = parameterCacheReader.getPar01BaseXp(difficulty);
            int par04Pct = parameterCacheReader.getPar04VariationPercent();
            if (attemptNumber <= 1) {
                appliedPar04Pct = par04Pct;
            } else if (attemptNumber <= maxRetries) {
                appliedPar04Pct = 0;
            } else {
                appliedPar04Pct = -par04Pct;
            }
            xpDelta = Math.max(0, (int) Math.round(baseXp * (1.0 + appliedPar04Pct / 100.0)));
            coinsDelta = parameterCacheReader.getPar03Coins(mandatory);
            entryType = "CHALLENGE_COMPLETED";
        }

        wallet.creditChallengeReward(xpDelta, coinsDelta, now);
        CourseStudentWalletEntity savedWallet = walletRepository.save(wallet);

        ObjectNode metadata = objectMapper.createObjectNode();
        metadata.put("challengeId", challengeId.toString());
        if (submissionId != null) {
            metadata.put("submissionId", submissionId.toString());
        }
        metadata.put("difficulty", difficulty);
        metadata.put("mandatory", mandatory);
        metadata.put("llmGenerated", llmGenerated);
        metadata.put("attemptNumber", attemptNumber);
        metadata.put("maxRetries", maxRetries);
        metadata.put("par04VariationPct", appliedPar04Pct);

        ledgerRepository.save(WalletLedgerEntity.append(
                courseId,
                studentUserId,
                eventId,
                entryType,
                xpDelta,
                coinsDelta,
                0,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                challengeId,
                metadata,
                now
        ));

        if (submissionId != null) {
            int eligibleBaseXp = llmGenerated ? 0 : xpDelta;
            SubmissionAiAdjustmentEntity adj = submissionAiAdjustmentRepository.findById(submissionId)
                    .orElseGet(() -> SubmissionAiAdjustmentEntity.create(
                            submissionId, courseId, studentUserId, challengeId, now));
            adj.markBaseCompleted(challengeId, eligibleBaseXp, now);
            if (adj.getPendingModifierPct() != null && adj.getPendingEvalEventId() != null && adj.getAppliedModifierPct() == null) {
                savedWallet = applyAiModifierAdjustment(
                        wallet,
                        adj,
                        adj.getPendingEvalEventId(),
                        adj.getPendingModifierPct(),
                        adj.getModelId(),
                        adj.getModelVersion(),
                        adj.getRubricVersion(),
                        now
                );
            } else {
                submissionAiAdjustmentRepository.save(adj);
            }
        }

        eventPublisher.publishWalletXpUpdated(
                courseId,
                studentUserId,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                savedWallet.getWalletVersion()
        );
        badgeService.awardBadgeIdempotent(courseId, studentUserId, "FIRST_BLOOD_SOLVER", null, now);
        if (savedWallet.getCompletedChallengesCount() >= 5) {
            badgeService.awardBadgeIdempotent(courseId, studentUserId, "STREAK_5_CHALLENGES", null, now);
        }
        if (savedWallet.getCompletedChallengesCount() >= 3 && savedWallet.getHistoricalLivesLost() == 0) {
            badgeService.awardBadgeIdempotent(courseId, studentUserId, "ZERO_LOSS_STREAK", null, now);
        }
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
    }

    private void handleAiEvaluationCompleted(UUID eventId, Map<String, Object> payload, Instant now) {
        UUID submissionId = readUuid(payload.get("submission_id"));
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        if (submissionId == null || courseId == null || studentUserId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);

        double rawModifier = readDouble(payload.get("modifier_pct"), 0.0);
        int maxPar05 = parameterCacheReader.getPar05AiModifierPercent();
        double clampedModifier = Math.max(-maxPar05, Math.min(maxPar05, rawModifier));
        String modelId = payload.get("model_id") != null ? String.valueOf(payload.get("model_id")) : "unknown";
        String modelVersion = payload.get("model_version") != null ? String.valueOf(payload.get("model_version")) : "unknown";
        String rubricVersion = payload.get("rubric_version") != null ? String.valueOf(payload.get("rubric_version")) : "v1.0.0";

        SubmissionAiAdjustmentEntity adj = submissionAiAdjustmentRepository.findById(submissionId)
                .orElseGet(() -> SubmissionAiAdjustmentEntity.create(
                        submissionId, courseId, studentUserId, null, now));

        if (!adj.isBaseCompleted()) {
            ObjectNode pendingMeta = objectMapper.createObjectNode();
            pendingMeta.put("submissionId", submissionId.toString());
            pendingMeta.put("rawModifierPct", rawModifier);
            adj.storePendingEvaluation(eventId, clampedModifier, modelId, modelVersion, rubricVersion, pendingMeta, now);
            submissionAiAdjustmentRepository.save(adj);
            log.info("Evaluacion IA almacenada en espera de challenge.completed (orden invertido) submissionId={}", submissionId);
            return;
        }

        if (adj.getAppliedModifierPct() != null) {
            return;
        }

        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);
        CourseStudentWalletEntity savedWallet = applyAiModifierAdjustment(
                wallet, adj, eventId, clampedModifier, modelId, modelVersion, rubricVersion, now
        );

        eventPublisher.publishWalletXpUpdated(
                courseId,
                studentUserId,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                savedWallet.getWalletVersion()
        );
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
    }

    private void handleAiAppealOverridden(UUID eventId, Map<String, Object> payload, Instant now) {
        UUID submissionId = readUuid(payload.get("submission_id"));
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        if (submissionId == null || courseId == null || studentUserId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);

        double rawNewModifier = readDouble(payload.get("new_modifier_pct"), 0.0);
        int maxPar05 = parameterCacheReader.getPar05AiModifierPercent();
        double clampedNewModifier = Math.max(-maxPar05, Math.min(maxPar05, rawNewModifier));
        UUID appealId = readUuid(payload.get("appeal_id"));
        UUID resolvedBy = readUuid(payload.get("resolved_by"));
        String resolutionNote = payload.get("resolution_note") != null
                ? String.valueOf(payload.get("resolution_note"))
                : "";

        SubmissionAiAdjustmentEntity adj = submissionAiAdjustmentRepository.findById(submissionId)
                .orElseGet(() -> SubmissionAiAdjustmentEntity.create(
                        submissionId, courseId, studentUserId, null, now));

        if (!adj.isBaseCompleted()) {
            ObjectNode pendingMeta = objectMapper.createObjectNode();
            pendingMeta.put("submissionId", submissionId.toString());
            if (appealId != null) {
                pendingMeta.put("appealId", appealId.toString());
            }
            pendingMeta.put("overridePending", true);
            adj.storePendingEvaluation(
                    eventId,
                    clampedNewModifier,
                    adj.getModelId() != null ? adj.getModelId() : "appeal-override",
                    adj.getModelVersion() != null ? adj.getModelVersion() : "1.0",
                    adj.getRubricVersion() != null ? adj.getRubricVersion() : "v1.0.0",
                    pendingMeta,
                    now
            );
            submissionAiAdjustmentRepository.save(adj);
            return;
        }

        int baseXp = adj.getBaseXpAwarded() != null ? adj.getBaseXpAwarded() : 0;
        if (baseXp <= 0) {
            adj.markApplied(0.0, 0, adj.getModelId(), adj.getModelVersion(), adj.getRubricVersion(), now);
            submissionAiAdjustmentRepository.save(adj);
            return;
        }

        int previousAiXpDelta = adj.getAppliedXpDelta();
        int newTargetAiXpDelta = (int) Math.round(baseXp * (clampedNewModifier / 100.0));
        int differentialXp = newTargetAiXpDelta - previousAiXpDelta;

        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);
        if (differentialXp != 0) {
            wallet.applyXpAdjustment(differentialXp, now);
        }
        CourseStudentWalletEntity savedWallet = walletRepository.save(wallet);

        Double oldModifierPct = adj.getAppliedModifierPct();
        adj.markApplied(
                clampedNewModifier,
                newTargetAiXpDelta,
                adj.getModelId(),
                adj.getModelVersion(),
                adj.getRubricVersion(),
                now
        );
        submissionAiAdjustmentRepository.save(adj);

        ObjectNode metadata = objectMapper.createObjectNode();
        metadata.put("submissionId", submissionId.toString());
        if (appealId != null) {
            metadata.put("appealId", appealId.toString());
        }
        if (resolvedBy != null) {
            metadata.put("resolvedBy", resolvedBy.toString());
        }
        metadata.put("baseXpAwarded", baseXp);
        metadata.put("oldModifierPct", oldModifierPct != null ? oldModifierPct : 0.0);
        metadata.put("newModifierPct", clampedNewModifier);
        metadata.put("previousAiXpDelta", previousAiXpDelta);
        metadata.put("newTargetAiXpDelta", newTargetAiXpDelta);
        metadata.put("differentialXp", differentialXp);
        metadata.put("resolutionNote", resolutionNote);

        ledgerRepository.save(WalletLedgerEntity.append(
                courseId,
                studentUserId,
                eventId,
                "AI_APPEAL_OVERRIDE_ADJUSTMENT",
                differentialXp,
                0,
                0,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                submissionId,
                metadata,
                now
        ));

        eventPublisher.publishWalletXpUpdated(
                courseId,
                studentUserId,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                savedWallet.getWalletVersion()
        );
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
    }

    private CourseStudentWalletEntity applyAiModifierAdjustment(
            CourseStudentWalletEntity wallet,
            SubmissionAiAdjustmentEntity adj,
            UUID evalEventId,
            double clampedModifier,
            String modelId,
            String modelVersion,
            String rubricVersion,
            Instant now
    ) {
        int baseXp = adj.getBaseXpAwarded() != null ? adj.getBaseXpAwarded() : 0;
        if (baseXp <= 0) {
            adj.markApplied(0.0, 0, modelId, modelVersion, rubricVersion, now);
            submissionAiAdjustmentRepository.save(adj);
            return wallet;
        }

        int aiXpDelta = (int) Math.round(baseXp * (clampedModifier / 100.0));
        wallet.applyXpAdjustment(aiXpDelta, now);
        CourseStudentWalletEntity savedWallet = walletRepository.save(wallet);

        adj.markApplied(clampedModifier, aiXpDelta, modelId, modelVersion, rubricVersion, now);
        submissionAiAdjustmentRepository.save(adj);

        ObjectNode metadata = objectMapper.createObjectNode();
        metadata.put("submissionId", adj.getSubmissionId().toString());
        metadata.put("baseXpAwarded", baseXp);
        metadata.put("modifierPct", clampedModifier);
        metadata.put("modelId", modelId != null ? modelId : "");
        metadata.put("modelVersion", modelVersion != null ? modelVersion : "");
        metadata.put("rubricVersion", rubricVersion != null ? rubricVersion : "");

        ledgerRepository.save(WalletLedgerEntity.append(
                adj.getCourseId(),
                adj.getStudentUserId(),
                evalEventId,
                "AI_EVALUATION_MODIFIER",
                aiXpDelta,
                0,
                0,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                adj.getSubmissionId(),
                metadata,
                now
        ));
        return savedWallet;
    }

    private void handleChallengeFailed(UUID eventId, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        UUID challengeId = readUuid(payload.get("challenge_id"));
        if (courseId == null || studentUserId == null || !Boolean.TRUE.equals(payload.get("life_lost"))) {
            return;
        }
        ensureCourseConfigExists(courseId, now);
        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);
        var equippedShields = equipmentRepository.findEquippedShieldsForUpdate(courseId, studentUserId);
        if (!equippedShields.isEmpty()) {
            var shield = equippedShields.get(0);
            shield.consume(challengeId, eventId, now);
            equipmentRepository.save(shield);

            ObjectNode meta = objectMapper.createObjectNode();
            meta.put("equipmentId", shield.getId().toString());
            if (challengeId != null) {
                meta.put("challengeId", challengeId.toString());
            }
            meta.put("lifeSaved", true);
            meta.put("currentLivesAfter", wallet.getCurrentLives());
            meta.put("historicalLivesLost", wallet.getHistoricalLivesLost());
            ledgerRepository.save(WalletLedgerEntity.append(
                    courseId, studentUserId, eventId, "SHIELD_CONSUMED_LIFE_SAVED",
                    0, 0, 0, wallet.getTotalXp(), wallet.getAvailableCoins(), shield.getId(), meta, now
            ));
            eventPublisher.publishShieldConsumed(courseId, studentUserId, shield.getId(), challengeId);
            eventPublisher.publishWalletLivesUpdated(
                    courseId, studentUserId, wallet.getCurrentLives(), wallet.getMaxLives(),
                    wallet.getHistoricalLivesLost(), wallet.isRecoveryRequired(), wallet.getWalletVersion()
            );
            log.info("Escudo LIFE_SHIELD consumido salvando vida courseId={} userId={} shieldId={}",
                    courseId, studentUserId, shield.getId());
            return;
        }
        if (!wallet.deductLife(now)) {
            log.info("No se desconto vida porque currentLives ya es 0 courseId={} userId={}", courseId, studentUserId);
            return;
        }
        recordLifeChangeAndPublish(eventId, courseId, studentUserId, challengeId, "LIFE_LOST",
                readInt(payload.get("attempt_number"), 1), walletRepository.saveAndFlush(wallet), now);
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
    }

    private void handleLifeRecoveryCompleted(UUID eventId, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        UUID challengeId = readUuid(payload.get("challenge_id"));
        if (courseId == null || studentUserId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);
        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);
        if (!wallet.recoverSingleLife(now)) {
            log.info("Recuperacion de vida omitida por no cumplir transicion estricta 0->1 courseId={} userId={} currentLives={}",
                    courseId, studentUserId, wallet.getCurrentLives());
            return;
        }
        recordLifeChangeAndPublish(eventId, courseId, studentUserId, challengeId, "LIFE_RECOVERED",
                readInt(payload.get("attempt_number"), 1), walletRepository.save(wallet), now);
    }

    private void handleSurveyCompleted(Map<String, Object> payload, Instant now) {
        String surveyKind = payload.get("survey_kind") != null ? String.valueOf(payload.get("survey_kind")).trim() : "";
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        boolean gateSatisfied = Boolean.TRUE.equals(payload.get("gate_satisfied"));
        if (!"COURSE_CLOSING".equalsIgnoreCase(surveyKind) || courseId == null || studentUserId == null || !gateSatisfied) {
            return;
        }
        ensureCourseConfigExists(courseId, now);
        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);
        if (!wallet.isSurveyGateSatisfied()) {
            wallet.markSurveyGateSatisfied(now);
            walletRepository.save(wallet);
            log.info("Survey gate desbloqueado para courseId={} userId={}", courseId, studentUserId);
        }
    }

    private void handleGuidedTourCompleted(UUID eventId, Map<String, Object> payload, Instant now) {
        UUID courseId = readUuid(payload.get("course_id"));
        UUID studentUserId = readUuid(payload.get("user_id"));
        if (courseId == null || studentUserId == null) {
            return;
        }
        ensureCourseConfigExists(courseId, now);
        CourseStudentWalletEntity wallet = findOrCreateWalletForUpdate(courseId, studentUserId, null, null, now);
        if (ledgerRepository.existsByCourseIdAndStudentUserIdAndEntryType(courseId, studentUserId, "GUIDED_TOUR_REWARD")) {
            log.info("Recompensa Guided Tour ya acreditada previamente courseId={} userId={}", courseId, studentUserId);
            return;
        }
        int xpDelta = Math.max(0, readInt(payload.get("reward_xp"), 50));
        int coinsDelta = Math.max(0, readInt(payload.get("reward_coins"), 300));
        String badgeCode = payload.get("badge_code") != null ? String.valueOf(payload.get("badge_code")) : "ONBOARDING_PIONEER";

        wallet.creditGuidedTourReward(xpDelta, coinsDelta, now);
        CourseStudentWalletEntity savedWallet = walletRepository.save(wallet);

        ObjectNode metadata = objectMapper.createObjectNode();
        metadata.put("badgeCode", badgeCode);
        metadata.put("source", "GUIDED_TOUR");

        ledgerRepository.save(WalletLedgerEntity.append(
                courseId,
                studentUserId,
                eventId,
                "GUIDED_TOUR_REWARD",
                xpDelta,
                coinsDelta,
                0,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                courseId,
                metadata,
                now
        ));

        eventPublisher.publishWalletXpUpdated(
                courseId,
                studentUserId,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                savedWallet.getWalletVersion()
        );
        badgeService.awardBadgeIdempotent(courseId, studentUserId, badgeCode, null, now);
        rankingService.recomputeZonesAndEmitChanges(courseId, now);
    }

    private void recordLifeChangeAndPublish(
            UUID eventId,
            UUID courseId,
            UUID studentUserId,
            UUID challengeId,
            String entryType,
            int attemptNumber,
            CourseStudentWalletEntity savedWallet,
            Instant now
    ) {
        ObjectNode metadata = objectMapper.createObjectNode();
        if (challengeId != null) {
            metadata.put("challengeId", challengeId.toString());
        }
        metadata.put("attemptNumber", attemptNumber);
        metadata.put("currentLivesAfter", savedWallet.getCurrentLives());
        metadata.put("historicalLivesLost", savedWallet.getHistoricalLivesLost());
        metadata.put("recoveryRequired", savedWallet.isRecoveryRequired());

        ledgerRepository.save(WalletLedgerEntity.append(
                courseId,
                studentUserId,
                eventId,
                entryType,
                0,
                0,
                0,
                savedWallet.getTotalXp(),
                savedWallet.getAvailableCoins(),
                challengeId,
                metadata,
                now
        ));

        eventPublisher.publishWalletLivesUpdated(
                courseId,
                studentUserId,
                savedWallet.getCurrentLives(),
                savedWallet.getMaxLives(),
                savedWallet.getHistoricalLivesLost(),
                savedWallet.isRecoveryRequired(),
                savedWallet.getWalletVersion()
        );
    }

    private void ensureCourseConfigExists(UUID courseId, Instant now) {
        if (!courseConfigRepository.existsById(courseId)) {
            courseConfigRepository.save(CourseGamificationConfigEntity.createStub(courseId, now));
        }
    }

    private CourseStudentWalletEntity findOrCreateWalletForUpdate(
            UUID courseId,
            UUID studentUserId,
            String legajo,
            String email,
            Instant now
    ) {
        return walletRepository.findByCourseIdAndStudentUserIdForUpdate(courseId, studentUserId)
                .orElseGet(() -> {
                    LivesConfig lives = parameterCacheReader.getPar12LivesConfig();
                    String cleanLegajo = legajo != null && !legajo.isBlank() ? legajo.trim() : null;
                    String cleanEmail = email != null && !email.isBlank() ? email.trim().toLowerCase() : null;
                    return walletRepository.saveAndFlush(CourseStudentWalletEntity.create(
                            courseId,
                            studentUserId,
                            cleanLegajo,
                            cleanEmail,
                            lives.initial(),
                            lives.max(),
                            now
                    ));
                });
    }

    private UUID readUuid(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
            return null;
        }
        return UUID.fromString(text);
    }

    private int readInt(Object raw, int defaultValue) {
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw != null) {
            try {
                return Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    private double readDouble(Object raw, double defaultValue) {
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        if (raw != null) {
            try {
                return Double.parseDouble(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public record WalletView(
            UUID id,
            UUID courseId,
            UUID studentUserId,
            String legajo,
            int totalXp,
            int availableCoins,
            int blockedCoins,
            int currentLives,
            int maxLives,
            int historicalLivesLost,
            int completedChallengesCount,
            int badgesCount,
            boolean recoveryRequired,
            long walletVersion,
            int level,
            int maxLevel,
            Integer nextLevelMinXp,
            int levelProgressPercent
    ) {
        public static WalletView from(CourseStudentWalletEntity w, LevelProgress progress) {
            return new WalletView(
                    w.getId(),
                    w.getCourseId(),
                    w.getStudentUserId(),
                    w.getLegajo(),
                    w.getTotalXp(),
                    w.getAvailableCoins(),
                    w.getBlockedCoins(),
                    w.getCurrentLives(),
                    w.getMaxLives(),
                    w.getHistoricalLivesLost(),
                    w.getCompletedChallengesCount(),
                    w.getBadgesCount(),
                    w.isRecoveryRequired(),
                    w.getWalletVersion(),
                    progress.level(),
                    progress.maxLevel(),
                    progress.nextLevelMinXp(),
                    progress.progressPercent()
            );
        }
    }

    public record LedgerEntryView(
            UUID id,
            UUID courseId,
            UUID studentUserId,
            UUID sourceEventId,
            String entryType,
            int xpDelta,
            int coinsDelta,
            int blockedCoinsDelta,
            int xpBalanceAfter,
            int coinsBalanceAfter,
            UUID referenceId,
            JsonNode metadata,
            Instant createdAt
    ) {
        public static LedgerEntryView from(WalletLedgerEntity e) {
            return new LedgerEntryView(
                    e.getId(),
                    e.getCourseId(),
                    e.getStudentUserId(),
                    e.getSourceEventId(),
                    e.getEntryType(),
                    e.getXpDelta(),
                    e.getCoinsDelta(),
                    e.getBlockedCoinsDelta(),
                    e.getXpBalanceAfter(),
                    e.getCoinsBalanceAfter(),
                    e.getReferenceId(),
                    e.getMetadataJson(),
                    e.getCreatedAt()
            );
        }
    }
}
