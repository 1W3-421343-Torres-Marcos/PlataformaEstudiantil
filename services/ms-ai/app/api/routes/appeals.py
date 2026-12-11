from uuid import UUID

from fastapi import APIRouter, Query, Request

from app.core.security import get_current_user
from app.domain.services.appeal_service import (
    AppealService,
    CreateAppealRequest,
    ResolveAppealRequest,
)

router = APIRouter(prefix="/api/v1/ai", tags=["Appeals"])
_appeal_service = AppealService()


@router.post("/courses/{course_id}/appeals", status_code=201)
async def create_appeal(
    course_id: UUID, body: CreateAppealRequest, request: Request
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _appeal_service.create_appeal(session, course_id, body, actor)


@router.get("/courses/{course_id}/appeals")
async def list_appeals(
    course_id: UUID,
    request: Request,
    status: str | None = Query(default=None),
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        items = await _appeal_service.list_appeals(
            session, course_id, actor, status_filter=status
        )
    return {"items": items}


@router.post("/courses/{course_id}/appeals/{appeal_id}/resolve")
async def resolve_appeal(
    course_id: UUID,
    appeal_id: UUID,
    body: ResolveAppealRequest,
    request: Request,
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _appeal_service.resolve_appeal(
            session,
            course_id,
            appeal_id,
            body,
            actor,
            redis_client=request.app.state.redis_client,
            event_publisher=getattr(request.app.state, "event_publisher", None),
        )
