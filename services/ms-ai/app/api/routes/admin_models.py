from fastapi import APIRouter, Query, Request

from app.core.security import get_current_user
from app.domain.services.model_config_service import (
    ModelConfigService,
    UpdateModelAssignmentRequest,
)

router = APIRouter(prefix="/api/v1/ai/admin/models", tags=["AdminModels"])
_service = ModelConfigService()


@router.get("")
async def list_models(request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        items = await _service.list_assignments(session)
    return {"items": items}


@router.get("/audit")
async def list_model_audit(
    request: Request,
    function_name: str | None = Query(default=None, alias="functionName"),
    limit: int = Query(default=50, ge=1, le=200),
) -> dict:
    async with request.app.state.session_factory() as session:
        items = await _service.list_audit(session, function_name=function_name, limit=limit)
    return {"items": items}


@router.put("/{function_name}")
async def update_model_assignment(
    function_name: str,
    body: UpdateModelAssignmentRequest,
    request: Request,
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.update_assignment(session, function_name, body, actor)
