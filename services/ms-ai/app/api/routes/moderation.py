from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Request
from pydantic import BaseModel, Field

from app.domain.services.moderator_service import ModeratorService

router = APIRouter(prefix="/api/v1/ai/internal", tags=["Moderation"])

_moderator_service = ModeratorService()


class ModerateTextRequest(BaseModel):
    context: Literal["SURVEY_COMMENT", "CHAT_SOCIAL", "CHAT_ACADEMIC"]
    text: str = Field(min_length=1, max_length=4000)
    courseId: UUID | None = None


@router.post("/moderate")
async def moderate_text(request: Request, body: ModerateTextRequest) -> dict:
    # For SURVEY_COMMENT, courseId is ignored at both contract and persistence level.
    safe_course_id = None if body.context == "SURVEY_COMMENT" else body.courseId
    async with request.app.state.session_factory() as session:
        decision = await _moderator_service.moderate(
            session=session,
            llm_gateway=request.app.state.llm_gateway,
            context=body.context,
            text=body.text,
            course_id=safe_course_id,
        )
    return decision.to_api_dict()
