from uuid import UUID

from fastapi import APIRouter, Request

from app.core.security import get_current_user
from app.domain.services.tutor_service import TutorChatRequest, TutorService

router = APIRouter(prefix="/api/v1/ai", tags=["Tutor"])
_tutor_service = TutorService()


@router.post("/tutor/chat")
async def tutor_chat(body: TutorChatRequest, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _tutor_service.chat(
            session,
            body,
            actor,
            redis_client=request.app.state.redis_client,
            transcript_repo=request.app.state.transcript_repo,
            llm_gateway=request.app.state.llm_gateway,
            event_publisher=getattr(request.app.state, "event_publisher", None),
        )


@router.get("/courses/{course_id}/incidents")
async def list_course_incidents(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        items = await _tutor_service.list_incidents(session, course_id, actor)
    return {"items": items}


@router.post("/courses/{course_id}/incidents/{incident_id}/ack")
async def acknowledge_course_incident(
    course_id: UUID, incident_id: UUID, request: Request
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _tutor_service.acknowledge_incident(session, course_id, incident_id, actor)
