package com.codepath.gamification;

import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.SubmissionAiAdjustmentEntity;
import com.codepath.gamification.domain.model.WalletLedgerEntity;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.SubmissionAiAdjustmentRepository;
import com.codepath.gamification.domain.repository.WalletLedgerRepository;
import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.messaging.EventEnvelope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;

class AiModifierIntegrationTest extends AbstractGamificationIntegrationTest {

    @Autowired
    private WalletLedgerService walletLedgerService;

    @Autowired
    private CourseStudentWalletRepository walletRepository;

    @Autowired
    private WalletLedgerRepository ledgerRepository;

    @Autowired
    private SubmissionAiAdjustmentRepository adjustmentRepository;

    @BeforeEach
    void setUp() {
        reset(rabbitTemplate);
    }

    @Test
    void appliesPar05PositiveModifierAppendOnlyWithoutMutatingBaseEntry() {
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID challengeId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();

        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "cid-1", "ms-academic",
                Map.of(
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "challenge_id", challengeId.toString(),
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "is_llm_generated", false,
                        "attempt_number", 1,
                        "max_retries", 2
                )
        ));

        UUID evalEventId = UUID.randomUUID();
        EventEnvelope evalEvent = new EventEnvelope(
                evalEventId, "ai.evaluation.completed", "1.0", Instant.now(), "cid-2", "ms-ai",
                Map.of(
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "modifier_pct", 20.0,
                        "model_id", "mock/codepath-evaluator-v1",
                        "model_version", "2026.1",
                        "rubric_version", "v1.0.0"
                )
        );
        assertThat(walletLedgerService.handleEvent(evalEvent)).isTrue();
        assertThat(walletLedgerService.handleEvent(evalEvent)).isFalse();

        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(wallet.getTotalXp()).isEqualTo(138);

        List<WalletLedgerEntity> entries = ledgerRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, studentId);
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).getEntryType()).isEqualTo("AI_EVALUATION_MODIFIER");
        assertThat(entries.get(0).getXpDelta()).isEqualTo(23);
        assertThat(entries.get(1).getEntryType()).isEqualTo("CHALLENGE_COMPLETED");
        assertThat(entries.get(1).getXpDelta()).isEqualTo(115);
    }

    @Test
    void supportsInvertedOrderWhenEvaluationArrivesBeforeChallengeCompleted() {
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID challengeId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();

        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "ai.evaluation.completed", "1.0", Instant.now(), "cid-inv-1", "ms-ai",
                Map.of(
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "modifier_pct", -10.0,
                        "model_id", "mock/codepath-evaluator-v1",
                        "model_version", "2026.1",
                        "rubric_version", "v1.0.0"
                )
        ));

        SubmissionAiAdjustmentEntity pending = adjustmentRepository.findById(submissionId).orElseThrow();
        assertThat(pending.isBaseCompleted()).isFalse();
        assertThat(pending.getPendingModifierPct()).isEqualTo(-10.0);

        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "cid-inv-2", "ms-academic",
                Map.of(
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "challenge_id", challengeId.toString(),
                        "difficulty", "BASICO",
                        "mandatory", false,
                        "is_llm_generated", false,
                        "attempt_number", 1,
                        "max_retries", 2
                )
        ));

        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(wallet.getTotalXp()).isEqualTo(104);
        SubmissionAiAdjustmentEntity applied = adjustmentRepository.findById(submissionId).orElseThrow();
        assertThat(applied.isBaseCompleted()).isTrue();
        assertThat(applied.getAppliedModifierPct()).isEqualTo(-10.0);
        assertThat(applied.getAppliedXpDelta()).isEqualTo(-11);
    }

    @Test
    void zeroBaseXpDueToAntiFarmingNeverReceivesOrLosesAiModifier() {
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID challengeId = UUID.randomUUID();
        UUID sub1 = UUID.randomUUID();
        UUID sub2 = UUID.randomUUID();

        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "cid-af-1", "ms-academic",
                Map.of(
                        "submission_id", sub1.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "challenge_id", challengeId.toString(),
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "is_llm_generated", false,
                        "attempt_number", 1,
                        "max_retries", 2
                )
        ));

        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "cid-af-2", "ms-academic",
                Map.of(
                        "submission_id", sub2.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "challenge_id", challengeId.toString(),
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "is_llm_generated", false,
                        "attempt_number", 2,
                        "max_retries", 2
                )
        ));

        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "ai.evaluation.completed", "1.0", Instant.now(), "cid-af-3", "ms-ai",
                Map.of(
                        "submission_id", sub2.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "modifier_pct", 20.0,
                        "model_id", "mock/codepath-evaluator-v1",
                        "model_version", "2026.1",
                        "rubric_version", "v1.0.0"
                )
        ));

        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(wallet.getTotalXp()).isEqualTo(115);
        SubmissionAiAdjustmentEntity adj2 = adjustmentRepository.findById(sub2).orElseThrow();
        assertThat(adj2.getAppliedXpDelta()).isZero();
    }

    @Test
    void appliesDifferentialXpAppendOnlyWhenAppealOverridesEvaluationAndRespectsZeroBaseGuard() {
        UUID courseId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID challengeId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID repeatedSubmissionId = UUID.randomUUID();
        UUID professorId = UUID.randomUUID();

        // 1. Base submission: 115 XP (BASICO mandatory)
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "cid-ov-1", "ms-academic",
                Map.of(
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "challenge_id", challengeId.toString(),
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "is_llm_generated", false,
                        "attempt_number", 1,
                        "max_retries", 2
                )
        ));

        // 2. Initial AI evaluation: -10% -> round(-11.5) = -11 XP -> total 104 XP
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "ai.evaluation.completed", "1.0", Instant.now(), "cid-ov-2", "ms-ai",
                Map.of(
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "modifier_pct", -10.0,
                        "model_id", "mock/codepath-evaluator-v1",
                        "model_version", "2026.1",
                        "rubric_version", "v1.0.0"
                )
        ));

        // 3. Appeal override approved to +20% (target +23 XP, differential +34 XP -> total 138 XP)
        EventEnvelope overrideEvent = new EventEnvelope(
                UUID.randomUUID(), "ai.appeal.overridden", "1.0", Instant.now(), "cid-ov-3", "ms-ai",
                Map.of(
                        "appeal_id", UUID.randomUUID().toString(),
                        "evaluation_id", UUID.randomUUID().toString(),
                        "submission_id", submissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "old_modifier_pct", -10.0,
                        "new_modifier_pct", 20.0,
                        "resolved_by", professorId.toString(),
                        "resolution_note", "Autonomia correctamente demostrada en los turnos"
                )
        );
        assertThat(walletLedgerService.handleEvent(overrideEvent)).isTrue();
        assertThat(walletLedgerService.handleEvent(overrideEvent)).isFalse();

        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(wallet.getTotalXp()).isEqualTo(138);

        List<WalletLedgerEntity> entries = ledgerRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, studentId);
        assertThat(entries).hasSize(3);
        assertThat(entries.get(0).getEntryType()).isEqualTo("AI_APPEAL_OVERRIDE_ADJUSTMENT");
        assertThat(entries.get(0).getXpDelta()).isEqualTo(34);
        assertThat(entries.get(1).getEntryType()).isEqualTo("AI_EVALUATION_MODIFIER");
        assertThat(entries.get(1).getXpDelta()).isEqualTo(-11);
        assertThat(entries.get(2).getEntryType()).isEqualTo("CHALLENGE_COMPLETED");
        assertThat(entries.get(2).getXpDelta()).isEqualTo(115);

        SubmissionAiAdjustmentEntity updatedAdj = adjustmentRepository.findById(submissionId).orElseThrow();
        assertThat(updatedAdj.getAppliedModifierPct()).isEqualTo(20.0);
        assertThat(updatedAdj.getAppliedXpDelta()).isEqualTo(23);

        // 4. Zero-base (anti-farming) submission appealed must also keep 0 XP differential
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "challenge.completed", "1.0", Instant.now(), "cid-ov-4", "ms-academic",
                Map.of(
                        "submission_id", repeatedSubmissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "challenge_id", challengeId.toString(),
                        "difficulty", "BASICO",
                        "mandatory", true,
                        "is_llm_generated", false,
                        "attempt_number", 2,
                        "max_retries", 2
                )
        ));
        walletLedgerService.handleEvent(new EventEnvelope(
                UUID.randomUUID(), "ai.appeal.overridden", "1.0", Instant.now(), "cid-ov-5", "ms-ai",
                Map.of(
                        "appeal_id", UUID.randomUUID().toString(),
                        "evaluation_id", UUID.randomUUID().toString(),
                        "submission_id", repeatedSubmissionId.toString(),
                        "course_id", courseId.toString(),
                        "user_id", studentId.toString(),
                        "old_modifier_pct", 0.0,
                        "new_modifier_pct", 20.0,
                        "resolved_by", professorId.toString(),
                        "resolution_note", "Override sobre entrega repetida"
                )
        ));

        CourseStudentWalletEntity walletAfterRepeat = walletRepository.findByCourseIdAndStudentUserId(courseId, studentId).orElseThrow();
        assertThat(walletAfterRepeat.getTotalXp()).isEqualTo(138);
    }
}
