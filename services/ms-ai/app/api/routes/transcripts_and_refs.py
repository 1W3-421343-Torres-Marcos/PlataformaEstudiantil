from uuid import UUID

from fastapi import APIRouter, Query, Request

from app.core.security import Role, get_current_user
from app.domain.services.reference_service import (
    ReferenceService,
    UpsertChallengeReferenceRequest,
)

router = APIRouter(prefix="/api/v1/ai", tags=["TranscriptsAndReferences"])
_ref_service = ReferenceService()


@router.get("/courses/{course_id}/transcripts")
async def list_course_transcripts(
    course_id: UUID,
    request: Request,
    student_id: UUID | None = Query(default=None, alias="studentId"),
    challenge_id: UUID | None = Query(default=None, alias="challengeId"),
    limit: int = Query(default=50, ge=1, le=200),
) -> dict:
    actor = get_current_user(request)
    effective_student_id = actor.user_id if actor.role == Role.ALUMNO else student_id
    items = await request.app.state.transcript_repo.list_by_course(
        course_id,
        student_user_id=effective_student_id,
        challenge_id=challenge_id,
        limit=limit,
    )
    return {"items": items}


@router.put("/challenges/{challenge_id}/reference")
async def upsert_challenge_reference(
    challenge_id: UUID,
    body: UpsertChallengeReferenceRequest,
    request: Request,
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _ref_service.upsert_reference(session, challenge_id, body, actor)


@router.get("/challenges/{challenge_id}/reference")
async def get_challenge_reference(
    challenge_id: UUID,
    request: Request,
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _ref_service.get_reference(session, challenge_id, actor)
