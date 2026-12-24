from datetime import datetime, timezone
from uuid import UUID, uuid4

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.domain.services.model_config_service import ModelConfigService
from app.infrastructure.database import AiDriftCheck, AiEvaluation
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher


class DriftService:
    """
    Deteccion de drift del evaluador IA respecto de PAR-15 y reporte de cohortes
    evaluadas con multiples versiones de modelo (RF-IA-32, RF-IA-33, PAR-15).
    """

    def __init__(self, model_config_service: ModelConfigService | None = None) -> None:
        self._model_config = model_config_service or ModelConfigService()

    async def run_drift_check(
        self,
        session: AsyncSession,
        *,
        trigger_reason: str = "MANUAL",
        observed_avg_deviation: float = 0.0,
        observed_max_dim_deviation: float = 0.0,
        par15_avg_threshold: float = 5.0,
        par15_dim_threshold: float = 10.0,
        event_publisher: RabbitMqEventPublisher | None = None,
        correlation_id: str | None = None,
    ) -> dict:
        assignment = await self._model_config.get_assignment(session, "EVALUATOR")
        drift_detected = (
            observed_avg_deviation > par15_avg_threshold
            or observed_max_dim_deviation > par15_dim_threshold
        )
        now = datetime.now(timezone.utc)
        check = AiDriftCheck(
            id=uuid4(),
            trigger_reason=trigger_reason[:64],
            model_id=assignment.primary_model,
            model_version=assignment.model_version,
            avg_deviation=round(float(observed_avg_deviation), 2),
            max_dim_deviation=round(float(observed_max_dim_deviation), 2),
            par15_avg_threshold=round(float(par15_avg_threshold), 2),
            par15_dim_threshold=round(float(par15_dim_threshold), 2),
            drift_detected=drift_detected,
            details_json={"requiresRecalibration": drift_detected},
            checked_at=now,
        )
        session.add(check)
        await session.commit()

        if drift_detected and event_publisher is not None:
            await event_publisher.publish(
                "ai.drift.detected",
                {
                    "drift_check_id": str(check.id),
                    "trigger_reason": check.trigger_reason,
                    "model_id": check.model_id,
                    "model_version": check.model_version,
                    "avg_deviation": check.avg_deviation,
                    "max_dim_deviation": check.max_dim_deviation,
                    "par15_avg_threshold": check.par15_avg_threshold,
                    "par15_dim_threshold": check.par15_dim_threshold,
                },
                correlation_id=correlation_id,
            )

        return self._serialize(check)

    async def list_checks(self, session: AsyncSession, limit: int = 30) -> list[dict]:
        rows = (
            await session.scalars(
                select(AiDriftCheck).order_by(AiDriftCheck.checked_at.desc()).limit(limit)
            )
        ).all()
        return [self._serialize(r) for r in rows]

    async def get_course_evaluator_cohorts(self, session: AsyncSession, course_id: UUID) -> dict:
        rows = (
            await session.execute(
                select(
                    AiEvaluation.model_id,
                    AiEvaluation.model_version,
                    func.count(AiEvaluation.id),
                )
                .where(AiEvaluation.course_id == course_id)
                .group_by(AiEvaluation.model_id, AiEvaluation.model_version)
            )
        ).all()
        cohorts = [
            {"modelId": r[0], "modelVersion": r[1], "evaluationCount": int(r[2])}
            for r in rows
        ]
        return {
            "courseId": str(course_id),
            "multiModelCohort": len(cohorts) > 1,
            "cohorts": cohorts,
        }

    @staticmethod
    def _serialize(r: AiDriftCheck) -> dict:
        return {
            "id": str(r.id),
            "triggerReason": r.trigger_reason,
            "modelId": r.model_id,
            "modelVersion": r.model_version,
            "avgDeviation": r.avg_deviation,
            "maxDimDeviation": r.max_dim_deviation,
            "par15AvgThreshold": r.par15_avg_threshold,
            "par15DimThreshold": r.par15_dim_threshold,
            "driftDetected": r.drift_detected,
            "checkedAt": r.checked_at.isoformat(),
        }
