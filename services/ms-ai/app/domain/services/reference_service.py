from datetime import datetime, timezone
from uuid import UUID

from pydantic import BaseModel, Field
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.infrastructure.database import ChallengeAiReference


class UpsertChallengeReferenceRequest(BaseModel):
    course_id: UUID | None = None
    reference_solution: str = Field(min_length=1)
    language: str = Field(default="python", min_length=1, max_length=32)
    topic_keywords: list[str] = Field(default_factory=list)


class ReferenceService:
    async def upsert_reference(
        self,
        session: AsyncSession,
        challenge_id: UUID,
        req: UpsertChallengeReferenceRequest,
        actor: AuthenticatedUser,
    ) -> dict:
        self._require_staff(actor)
        now = datetime.now(timezone.utc)
        existing = await session.get(ChallengeAiReference, challenge_id)
        keywords = [k.strip().lower() for k in req.topic_keywords if k and k.strip()]

        if existing is None:
            existing = ChallengeAiReference(
                challenge_id=challenge_id,
                course_id=req.course_id,
                reference_solution=req.reference_solution,
                language=req.language.strip().lower(),
                topic_keywords=keywords,
                updated_by=actor.user_id,
                updated_at=now,
            )
            session.add(existing)
        else:
            existing.course_id = req.course_id
            existing.reference_solution = req.reference_solution
            existing.language = req.language.strip().lower()
            existing.topic_keywords = keywords
            existing.updated_by = actor.user_id
            existing.updated_at = now

        await session.commit()
        return self._serialize(existing)

    async def get_reference(
        self,
        session: AsyncSession,
        challenge_id: UUID,
        actor: AuthenticatedUser,
    ) -> dict:
        self._require_staff(actor)
        row = await session.get(ChallengeAiReference, challenge_id)
        if row is None:
            raise DomainError(
                404,
                "CHALLENGE_REFERENCE_NOT_FOUND",
                "No existe solucion de referencia IA cargada para este desafio.",
            )
        return self._serialize(row)

    @staticmethod
    def _require_staff(actor: AuthenticatedUser) -> None:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(
                403,
                "REFERENCE_ACCESS_FORBIDDEN",
                "Las soluciones de referencia IA son exclusivas de ADMIN o PROFESOR.",
            )

    @staticmethod
    def _serialize(row: ChallengeAiReference) -> dict:
        return {
            "challengeId": str(row.challenge_id),
            "courseId": str(row.course_id) if row.course_id else None,
            "referenceSolution": row.reference_solution,
            "language": row.language,
            "topicKeywords": list(row.topic_keywords or []),
            "updatedBy": str(row.updated_by),
            "updatedAt": row.updated_at.isoformat(),
        }
