from uuid import UUID

from fastapi import APIRouter, Request
from pydantic import BaseModel, Field

from app.core.errors import DomainError
from app.core.security import Role, get_current_user
from app.domain.services.drift_service import DriftService

router = APIRouter(prefix="/api/v1/ai", tags=["Drift"])
_drift_service = DriftService()


class RunDriftCheckRequest(BaseModel):
    triggerReason: str = Field(default="MANUAL", max_length=64)
    observedAvgDeviation: float = Field(default=0.0, ge=0.0, le=100.0)
    observedMaxDimDeviation: float = Field(default=0.0, ge=0.0, le=100.0)


@router.post("/admin/drift/check")
async def run_drift_check(request: Request, body: RunDriftCheckRequest) -> dict:
    actor = get_current_user(request)
    if actor.role != Role.ADMIN:
        raise DomainError(403, "ADMIN_ROLE_REQUIRED", "Solo ADMIN puede ejecutar checks de drift.")
    par15 = await request.app.state.redis_client.get_parameter_value("PAR-15")
    avg_th = float(par15.get("avgDeviation", 5.0)) if isinstance(par15, dict) else 5.0
    dim_th = float(par15.get("maxDimDeviation", 10.0)) if isinstance(par15, dict) else 10.0
    async with request.app.state.session_factory() as session:
        return await _drift_service.run_drift_check(
            session,
            trigger_reason=body.triggerReason,
            observed_avg_deviation=body.observedAvgDeviation,
            observed_max_dim_deviation=body.observedMaxDimDeviation,
            par15_avg_threshold=avg_th,
            par15_dim_threshold=dim_th,
            event_publisher=getattr(request.app.state, "event_publisher", None),
            correlation_id=actor.correlation_id,
        )


@router.get("/admin/drift/checks")
async def list_drift_checks(request: Request) -> dict:
    actor = get_current_user(request)
    if actor.role != Role.ADMIN:
        raise DomainError(403, "ADMIN_ROLE_REQUIRED", "Solo ADMIN puede consultar historial de drift.")
    async with request.app.state.session_factory() as session:
        items = await _drift_service.list_checks(session)
    return {"items": items}


@router.get("/courses/{course_id}/evaluator-cohorts")
async def get_course_evaluator_cohorts(request: Request, course_id: UUID) -> dict:
    async with request.app.state.session_factory() as session:
        return await _drift_service.get_course_evaluator_cohorts(session, course_id)
