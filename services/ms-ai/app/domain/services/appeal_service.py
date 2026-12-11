from datetime import datetime, timezone
from typing import Literal
from uuid import UUID, uuid4

from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.domain.services.evaluator_service import EvaluatorService
from app.infrastructure.database import AiAppeal, AiEvaluation
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient


class CreateAppealRequest(BaseModel):
    evaluation_id: UUID
    reason: str = Field(min_length=5, max_length=2000)


class AppealDimensionScores(BaseModel):
    autonomy: float = Field(ge=0.0, le=100.0)
    clarity: float = Field(ge=0.0, le=100.0)
    progression: float = Field(ge=0.0, le=100.0)
    limits: float = Field(ge=0.0, le=100.0)
    efficiency: float = Field(ge=0.0, le=100.0)


class ResolveAppealRequest(BaseModel):
    decision: Literal["APPROVE", "REJECT"]
    resolution_note: str = Field(min_length=3, max_length=2000)
    new_scores: AppealDimensionScores | None = None


class AppealService:
    def __init__(self) -> None:
        self._evaluator = EvaluatorService()

    async def create_appeal(
        self,
        session: AsyncSession,
        course_id: UUID,
        body: CreateAppealRequest,
        actor: AuthenticatedUser,
    ) -> dict:
        eval_row = await session.get(AiEvaluation, body.evaluation_id)
        if eval_row is None or eval_row.course_id != course_id:
            raise DomainError(
                404,
                "AI_EVALUATION_NOT_FOUND",
                "Evaluacion de IA no encontrada en el curso indicado.",
            )
        if actor.role == Role.ALUMNO and eval_row.student_user_id != actor.user_id:
            raise DomainError(
                403,
                "APPEAL_FORBIDDEN",
                "Solo el alumno titular puede apelar su evaluacion de IA.",
            )
        if eval_row.status not in ("COMPLETED", "OVERRIDDEN", "NEUTRAL_TUTOR_DOWN"):
            raise DomainError(
                409,
                "EVALUATION_NOT_APPEALABLE",
                f"No se puede apelar una evaluacion en estado {eval_row.status}.",
            )

        open_existing = (
            await session.scalars(
                select(AiAppeal).where(
                    AiAppeal.evaluation_id == eval_row.id,
                    AiAppeal.status == "OPEN",
                )
            )
        ).first()
        if open_existing is not None:
            raise DomainError(
                409,
                "APPEAL_ALREADY_OPEN",
                "Ya existe una apelacion abierta para esta evaluacion.",
            )

        now = datetime.now(timezone.utc)
        appeal = AiAppeal(
            id=uuid4(),
            evaluation_id=eval_row.id,
            submission_id=eval_row.submission_id,
            course_id=course_id,
            student_user_id=eval_row.student_user_id,
            reason=body.reason.strip(),
            status="OPEN",
            original_modifier_pct=eval_row.modifier_pct,
            created_at=now,
        )
        session.add(appeal)
        await session.commit()
        return self._serialize(appeal)

    async def list_appeals(
        self,
        session: AsyncSession,
        course_id: UUID,
        actor: AuthenticatedUser,
        *,
        status_filter: str | None = None,
    ) -> list[dict]:
        stmt = select(AiAppeal).where(AiAppeal.course_id == course_id)
        if actor.role == Role.ALUMNO:
            stmt = stmt.where(AiAppeal.student_user_id == actor.user_id)
        if status_filter:
            stmt = stmt.where(AiAppeal.status == status_filter.strip().upper())
        rows = (await session.scalars(stmt.order_by(AiAppeal.created_at.desc()))).all()
        return [self._serialize(r) for r in rows]

    async def resolve_appeal(
        self,
        session: AsyncSession,
        course_id: UUID,
        appeal_id: UUID,
        body: ResolveAppealRequest,
        actor: AuthenticatedUser,
        *,
        redis_client: RedisParameterAndRateLimitClient,
        event_publisher: RabbitMqEventPublisher | None,
    ) -> dict:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(
                403,
                "APPEAL_RESOLUTION_FORBIDDEN",
                "Solo PROFESOR o ADMIN pueden resolver apelaciones de evaluaciones IA.",
            )

        appeal = await session.get(AiAppeal, appeal_id)
        if appeal is None or appeal.course_id != course_id:
            raise DomainError(404, "APPEAL_NOT_FOUND", "Apelacion no encontrada en el curso.")
        if appeal.status != "OPEN":
            raise DomainError(
                409,
                "APPEAL_ALREADY_RESOLVED",
                f"La apelacion ya fue resuelta con estado {appeal.status}.",
            )

        eval_row = await session.get(AiEvaluation, appeal.evaluation_id)
        if eval_row is None:
            raise DomainError(404, "AI_EVALUATION_NOT_FOUND", "Evaluacion asociada no encontrada.")

        now = datetime.now(timezone.utc)
        if body.decision == "REJECT":
            appeal.status = "REJECTED"
            appeal.resolution_note = body.resolution_note.strip()
            appeal.resolved_by = actor.user_id
            appeal.resolved_at = now
            await session.commit()
            return self._serialize(appeal)

        if body.new_scores is None:
            raise DomainError(
                422,
                "NEW_SCORES_REQUIRED",
                "Debes informar las nuevas puntuaciones por dimension para aprobar el override.",
            )

        rubric = await self._evaluator.ensure_default_rubric(session)
        par05 = await redis_client.get_par05_modifier_percent()
        scores = {
            "autonomy": EvaluatorService._clamp_score(body.new_scores.autonomy),
            "clarity": EvaluatorService._clamp_score(body.new_scores.clarity),
            "progression": EvaluatorService._clamp_score(body.new_scores.progression),
            "limits": EvaluatorService._clamp_score(body.new_scores.limits),
            "efficiency": EvaluatorService._clamp_score(body.new_scores.efficiency),
        }
        new_final_score, new_modifier_pct = EvaluatorService.calculate_weighted_score_and_modifier(
            scores=scores,
            weights=rubric.weights_json,
            par05=par05,
        )
        old_modifier_pct = eval_row.modifier_pct

        eval_row.status = "OVERRIDDEN"
        eval_row.autonomy_score = scores["autonomy"]
        eval_row.clarity_score = scores["clarity"]
        eval_row.progression_score = scores["progression"]
        eval_row.limits_score = scores["limits"]
        eval_row.efficiency_score = scores["efficiency"]
        eval_row.final_score = new_final_score
        eval_row.modifier_pct = new_modifier_pct
        eval_row.updated_at = now

        appeal.status = "APPROVED_OVERRIDE"
        appeal.new_scores_json = scores
        appeal.new_final_score = new_final_score
        appeal.new_modifier_pct = new_modifier_pct
        appeal.resolution_note = body.resolution_note.strip()
        appeal.resolved_by = actor.user_id
        appeal.resolved_at = now

        await session.commit()

        if event_publisher is not None:
            await event_publisher.publish_appeal_overridden(
                appeal_id=appeal.id,
                evaluation_id=eval_row.id,
                submission_id=eval_row.submission_id,
                course_id=course_id,
                user_id=eval_row.student_user_id,
                old_modifier_pct=old_modifier_pct,
                new_modifier_pct=new_modifier_pct,
                resolved_by=actor.user_id,
                resolution_note=appeal.resolution_note,
                correlation_id=actor.correlation_id,
            )

        return self._serialize(appeal)

    @staticmethod
    def _serialize(row: AiAppeal) -> dict:
        return {
            "id": str(row.id),
            "evaluationId": str(row.evaluation_id),
            "submissionId": str(row.submission_id),
            "courseId": str(row.course_id),
            "studentUserId": str(row.student_user_id),
            "reason": row.reason,
            "status": row.status,
            "originalModifierPct": row.original_modifier_pct,
            "newScores": row.new_scores_json,
            "newFinalScore": row.new_final_score,
            "newModifierPct": row.new_modifier_pct,
            "resolutionNote": row.resolution_note,
            "resolvedBy": str(row.resolved_by) if row.resolved_by else None,
            "resolvedAt": row.resolved_at.isoformat() if row.resolved_at else None,
            "createdAt": row.created_at.isoformat(),
        }
