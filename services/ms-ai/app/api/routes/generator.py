from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Request
from pydantic import BaseModel, Field

from app.domain.services.generator_service import ChallengeGeneratorService

router = APIRouter(prefix="/api/v1/ai", tags=["Generator"])
_generator_service = ChallengeGeneratorService()


class InternalGenerateChallengeRequest(BaseModel):
    courseId: UUID
    studentUserId: UUID
    topic: str = Field(min_length=2, max_length=200)
    difficulty: Literal["EASY", "MEDIUM", "HARD"] = "EASY"
    language: str = Field(default="python", min_length=1, max_length=32)


@router.post("/internal/generator/challenge")
async def generate_challenge_internal(
    request: Request, body: InternalGenerateChallengeRequest
) -> dict:
    async with request.app.state.session_factory() as session:
        return await _generator_service.generate_challenge(
            session,
            request.app.state.llm_gateway,
            course_id=body.courseId,
            student_user_id=body.studentUserId,
            topic=body.topic,
            difficulty=body.difficulty,
            language=body.language,
        )
