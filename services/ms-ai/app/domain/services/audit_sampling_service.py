import math
from datetime import datetime, timezone
from typing import Literal
from uuid import UUID, uuid4

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.domain.services.evaluator_service import EvaluatorService
from app.infrastructure.database import (
    AiAuditSample,
    AiEvaluation,
    AiRubric,
    CourseP90BorderProjection,
)
from app.infrastructure.mongo_transcripts import MongoTranscriptRepository
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient

AuditDecision = Literal["CONFIRM", "OVERRIDE"]


class AuditSamplingService:
    """
    Muestreo automatico de auditoria humana de IA (PAR-10, 10% por defecto),
    priorizando evaluaciones de alumnos en los bordes P90 (RF-IA-16..18).
    """

    def __init__(self, evaluator_service: EvaluatorService | None = None) -> None:
        self._evaluator = evaluator_service or EvaluatorService()

    async def upsert_p90_border_projection(
        self,
        session: AsyncSession,
        *,
        course_id: UUID,
        total_students: int,
        cut_size: int,
        border_student_ids: list[str],
    ) -> None:
        now = datetime.now(timezone.utc)
        row = await session.get(CourseP90BorderProjection, course_id)
        clean_ids = [str(item) for item in border_student_ids if item]
        if row is None:
            row = CourseP90BorderProjection(
                course_id=course_id,
                total_students=max(0, int(total_students)),
                cut_size=max(0, int(cut_size)),
                border_student_ids_json=clean_ids,
                updated_at=now,
            )
            session.add(row)
        else:
            row.total_students = max(0, int(total_students))
            row.cut_size = max(0, int(cut_size))
            row.border_student_ids_json = clean_ids
            row.updated_at = now
        await session.commit()

    async def maybe_sample_evaluation(
        self,
        session: AsyncSession,
        redis_client: RedisParameterAndRateLimitClient,
        evaluation: AiEvaluation,
    ) -> AiAuditSample | None:
        if evaluation.status != "COMPLETED" or evaluation.final_score is None:
            return None

        existing = (
            await session.scalars(
                select(AiAuditSample).where(AiAuditSample.evaluation_id == evaluation.id)
            )
        ).first()
        if existing is not None:
            return existing

        par10 = await redis_client.get_par10_audit_sample_percent()
        completed_count = int(
            await session.scalar(
                select(func.count())
                .select_from(AiEvaluation)
                .where(
                    AiEvaluation.course_id == evaluation.course_id,
                    AiEvaluation.status == "COMPLETED",
                )
            )
            or 0
        )
        sampled_count = int(
            await session.scalar(
                select(func.count())
                .select_from(AiAuditSample)
                .where(AiAuditSample.course_id == evaluation.course_id)
            )
            or 0
        )
        target_count = max(1, math.ceil(completed_count * par10 / 100.0)) if completed_count > 0 else 0

        proj = await session.get(CourseP90BorderProjection, evaluation.course_id)
        border_ids = set(proj.border_student_ids_json or []) if proj is not None else set()
        is_p90_border = str(evaluation.student_user_id) in border_ids

        sampling_reason: str | None = None
        if is_p90_border:
            # P90 border evaluations are always prioritized into human audit.
            p90_sampled = int(
                await session.scalar(
                    select(func.count())
                    .select_from(AiAuditSample)
                    .where(
                        AiAuditSample.course_id == evaluation.course_id,
                        AiAuditSample.sampling_reason == "P90_BORDER",
                    )
                )
                or 0
            )
            if sampled_count < target_count or p90_sampled < max(1, target_count):
                sampling_reason = "P90_BORDER"
        elif sampled_count < target_count:
            sampling_reason = "RANDOM_10PCT"

        if sampling_reason is None:
            return None

        sample = AiAuditSample(
            id=uuid4(),
            evaluation_id=evaluation.id,
            submission_id=evaluation.submission_id,
            course_id=evaluation.course_id,
            student_user_id=evaluation.student_user_id,
            sampling_reason=sampling_reason,
            par10_percent_snapshot=par10,
            status="PENDING_REVIEW",
            original_final_score=float(evaluation.final_score),
            original_modifier_pct=float(evaluation.modifier_pct),
            created_at=datetime.now(timezone.utc),
        )
        session.add(sample)
        await session.commit()
        return sample

    async def list_course_samples(
        self,
        session: AsyncSession,
        redis_client: RedisParameterAndRateLimitClient,
        course_id: UUID,
        actor: AuthenticatedUser,
        *,
        status_filter: str | None = None,
    ) -> dict:
        self._require_staff(actor)

        stmt = select(AiAuditSample).where(AiAuditSample.course_id == course_id)
        if status_filter:
            norm = status_filter.strip().upper()
            if norm not in ("PENDING_REVIEW", "CONFIRMED", "OVERRIDDEN"):
                raise DomainError(400, "INVALID_AUDIT_STATUS", f"Estado invalido: {status_filter}")
            stmt = stmt.where(AiAuditSample.status == norm)
        stmt = stmt.order_by(AiAuditSample.created_at.desc())

        rows = (await session.scalars(stmt)).all()
        eval_ids = [r.evaluation_id for r in rows]
        eval_map: dict[UUID, AiEvaluation] = {}
        if eval_ids:
            evals = (
                await session.scalars(select(AiEvaluation).where(AiEvaluation.id.in_(eval_ids)))
            ).all()
            eval_map = {e.id: e for e in evals}

        par10 = await redis_client.get_par10_audit_sample_percent()
        completed_count = int(
            await session.scalar(
                select(func.count())
                .select_from(AiEvaluation)
                .where(AiEvaluation.course_id == course_id, AiEvaluation.status == "COMPLETED")
            )
            or 0
        )
        all_samples_count = int(
            await session.scalar(
                select(func.count())
                .select_from(AiAuditSample)
                .where(AiAuditSample.course_id == course_id)
            )
            or 0
        )
        p90_count = int(
            await session.scalar(
                select(func.count())
                .select_from(AiAuditSample)
                .where(
                    AiAuditSample.course_id == course_id,
                    AiAuditSample.sampling_reason == "P90_BORDER",
                )
            )
            or 0
        )
        target_count = max(1, math.ceil(completed_count * par10 / 100.0)) if completed_count > 0 else 0

        return {
            "coverage": {
                "completedCount": completed_count,
                "sampledCount": all_samples_count,
                "targetCount": target_count,
                "par10Percent": par10,
                "p90BorderCount": p90_count,
            },
            "items": [self._serialize(r, eval_map.get(r.evaluation_id)) for r in rows],
        }

    async def get_sample_transcript(
        self,
        session: AsyncSession,
        transcript_repo: MongoTranscriptRepository,
        course_id: UUID,
        sample_id: UUID,
        actor: AuthenticatedUser,
    ) -> dict:
        self._require_staff(actor)
        sample = await self._require_sample(session, course_id, sample_id)
        evaluation = await session.get(AiEvaluation, sample.evaluation_id)
        if evaluation is None:
            raise DomainError(404, "AI_EVALUATION_NOT_FOUND", "Evaluacion asociada no encontrada.")

        sessions = await transcript_repo.list_by_course(
            course_id,
            student_user_id=evaluation.student_user_id,
            challenge_id=evaluation.challenge_id,
            limit=20,
        )
        return {
            "sampleId": str(sample.id),
            "evaluationId": str(evaluation.id),
            "challengeId": str(evaluation.challenge_id),
            "studentUserId": str(evaluation.student_user_id),
            "sessions": sessions,
        }

    async def review_sample(
        self,
        session: AsyncSession,
        redis_client: RedisParameterAndRateLimitClient,
        event_publisher: RabbitMqEventPublisher | None,
        *,
        course_id: UUID,
        sample_id: UUID,
        decision: AuditDecision,
        new_scores: dict[str, float] | None,
        note: str,
        actor: AuthenticatedUser,
    ) -> dict:
        self._require_staff(actor)
        clean_note = (note or "").strip()
        if len(clean_note) < 3:
            raise DomainError(400, "AUDIT_NOTE_REQUIRED", "Debe registrar una nota de auditoria valida.")

        sample = await self._require_sample(session, course_id, sample_id)
        if sample.status != "PENDING_REVIEW":
            raise DomainError(409, "AUDIT_SAMPLE_ALREADY_REVIEWED", "Esta muestra ya fue auditada.")

        evaluation = await session.get(AiEvaluation, sample.evaluation_id)
        if evaluation is None:
            raise DomainError(404, "AI_EVALUATION_NOT_FOUND", "Evaluacion asociada no encontrada.")

        now = datetime.now(timezone.utc)
        old_modifier_pct = float(evaluation.modifier_pct)
        new_modifier_pct = old_modifier_pct

        if decision == "CONFIRM":
            sample.status = "CONFIRMED"
            sample.reviewed_final_score = float(evaluation.final_score or sample.original_final_score)
            sample.reviewed_modifier_pct = old_modifier_pct
            sample.reviewed_scores_json = {
                "autonomy": evaluation.autonomy_score,
                "clarity": evaluation.clarity_score,
                "progression": evaluation.progression_score,
                "limits": evaluation.limits_score,
                "efficiency": evaluation.efficiency_score,
            }
        elif decision == "OVERRIDE":
            if not new_scores:
                raise DomainError(400, "OVERRIDE_SCORES_REQUIRED", "Debe enviar las 5 dimensiones para hacer override.")
            required_dims = ("autonomy", "clarity", "progression", "limits", "efficiency")
            clean_scores = {}
            for dim in required_dims:
                if dim not in new_scores:
                    raise DomainError(400, "OVERRIDE_SCORES_REQUIRED", f"Falta la dimension {dim}.")
                clean_scores[dim] = max(0.0, min(100.0, float(new_scores[dim])))

            rubric = await session.get(AiRubric, evaluation.rubric_version)
            weights = (
                rubric.weights_json
                if rubric is not None
                else {"autonomy": 0.30, "clarity": 0.25, "progression": 0.20, "limits": 0.15, "efficiency": 0.10}
            )
            par05 = await redis_client.get_par05_modifier_percent()
            new_final_score, new_modifier_pct = self._evaluator.calculate_weighted_score_and_modifier(
                scores=clean_scores,
                weights=weights,
                par05=par05,
            )

            evaluation.autonomy_score = clean_scores["autonomy"]
            evaluation.clarity_score = clean_scores["clarity"]
            evaluation.progression_score = clean_scores["progression"]
            evaluation.limits_score = clean_scores["limits"]
            evaluation.efficiency_score = clean_scores["efficiency"]
            evaluation.final_score = new_final_score
            evaluation.modifier_pct = new_modifier_pct
            evaluation.updated_at = now

            sample.status = "OVERRIDDEN"
            sample.reviewed_scores_json = clean_scores
            sample.reviewed_final_score = new_final_score
            sample.reviewed_modifier_pct = new_modifier_pct
        else:
            raise DomainError(400, "INVALID_AUDIT_DECISION", "Decision valida: CONFIRM o OVERRIDE.")

        sample.review_note = clean_note
        sample.reviewed_by = actor.user_id
        sample.reviewed_at = now
        await session.commit()

        if event_publisher is not None:
            await event_publisher.publish_audit_reviewed(
                sample_id=sample.id,
                evaluation_id=evaluation.id,
                submission_id=evaluation.submission_id,
                course_id=course_id,
                user_id=evaluation.student_user_id,
                sampling_reason=sample.sampling_reason,
                decision=decision,
                old_modifier_pct=old_modifier_pct,
                new_modifier_pct=new_modifier_pct,
                reviewed_by=actor.user_id,
                review_note=clean_note,
                correlation_id=actor.correlation_id,
            )
            if decision == "OVERRIDE":
                await event_publisher.publish_appeal_overridden(
                    appeal_id=sample.id,
                    evaluation_id=evaluation.id,
                    submission_id=evaluation.submission_id,
                    course_id=course_id,
                    user_id=evaluation.student_user_id,
                    old_modifier_pct=old_modifier_pct,
                    new_modifier_pct=new_modifier_pct,
                    resolved_by=actor.user_id,
                    resolution_note=clean_note,
                    correlation_id=actor.correlation_id,
                )

        return self._serialize(sample, evaluation)

    @staticmethod
    def _require_staff(actor: AuthenticatedUser) -> None:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(
                403,
                "AUDIT_ACCESS_FORBIDDEN",
                "Solo ADMIN o PROFESOR pueden acceder a la bandeja de auditoria humana.",
            )

    @staticmethod
    async def _require_sample(session: AsyncSession, course_id: UUID, sample_id: UUID) -> AiAuditSample:
        row = (
            await session.scalars(
                select(AiAuditSample).where(
                    AiAuditSample.id == sample_id,
                    AiAuditSample.course_id == course_id,
                )
            )
        ).first()
        if row is None:
            raise DomainError(404, "AUDIT_SAMPLE_NOT_FOUND", "Muestra de auditoria no encontrada.")
        return row

    @staticmethod
    def _serialize(sample: AiAuditSample, evaluation: AiEvaluation | None) -> dict:
        return {
            "id": str(sample.id),
            "evaluationId": str(sample.evaluation_id),
            "submissionId": str(sample.submission_id),
            "courseId": str(sample.course_id),
            "studentUserId": str(sample.student_user_id),
            "samplingReason": sample.sampling_reason,
            "par10PercentSnapshot": sample.par10_percent_snapshot,
            "status": sample.status,
            "originalFinalScore": sample.original_final_score,
            "originalModifierPct": sample.original_modifier_pct,
            "currentScores": {
                "autonomy": evaluation.autonomy_score,
                "clarity": evaluation.clarity_score,
                "progression": evaluation.progression_score,
                "limits": evaluation.limits_score,
                "efficiency": evaluation.efficiency_score,
            }
            if evaluation is not None
            else None,
            "reviewedScores": sample.reviewed_scores_json,
            "reviewedFinalScore": sample.reviewed_final_score,
            "reviewedModifierPct": sample.reviewed_modifier_pct,
            "reviewNote": sample.review_note,
            "reviewedBy": str(sample.reviewed_by) if sample.reviewed_by else None,
            "reviewedAt": sample.reviewed_at.isoformat() if sample.reviewed_at else None,
            "createdAt": sample.created_at.isoformat(),
        }
