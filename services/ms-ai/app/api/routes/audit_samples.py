from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Query, Request
from pydantic import BaseModel, Field

from app.core.security import get_current_user
from app.domain.services.audit_sampling_service import AuditSamplingService

router = APIRouter(prefix="/api/v1/ai/courses/{course_id}/audit-samples", tags=["AuditSamples"])

_service = AuditSamplingService()


class ReviewAuditSampleRequest(BaseModel):
    decision: Literal["CONFIRM", "OVERRIDE"]
    note: str = Field(min_length=3, max_length=1000)
    newScores: dict[str, float] | None = None


@router.get("")
async def list_audit_samples(
    request: Request,
    course_id: UUID,
    status: str | None = Query(default=None),
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.list_course_samples(
            session,
            request.app.state.redis_client,
            course_id,
            actor,
            status_filter=status,
        )


@router.get("/{sample_id}/transcript")
async def get_audit_sample_transcript(
    request: Request,
    course_id: UUID,
    sample_id: UUID,
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.get_sample_transcript(
            session,
            request.app.state.transcript_repo,
            course_id,
            sample_id,
            actor,
        )


@router.post("/{sample_id}/review")
async def review_audit_sample(
    request: Request,
    course_id: UUID,
    sample_id: UUID,
    body: ReviewAuditSampleRequest,
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.review_sample(
            session,
            request.app.state.redis_client,
            request.app.state.event_publisher,
            course_id=course_id,
            sample_id=sample_id,
            decision=body.decision,
            new_scores=body.newScores,
            note=body.note,
            actor=actor,
        )
