from datetime import datetime, timezone
from typing import Any
from uuid import UUID

from motor.motor_asyncio import AsyncIOMotorDatabase


class MongoTranscriptRepository:
    """
    Repositorio exclusivo sobre MongoDB ai_transcripts (coleccion transcripts).
    Almacena interacciones completas alumno-IA + metadata y caidas del Tutor.
    """

    def __init__(self, db: AsyncIOMotorDatabase) -> None:
        self._db = db
        self._collection = db["transcripts"]

    async def ping(self) -> bool:
        try:
            result = await self._db.command("ping")
            return bool(result.get("ok"))
        except Exception:  # noqa: BLE001
            return False

    async def ensure_indexes(self) -> None:
        await self._collection.create_index("session_id", unique=True)
        await self._collection.create_index(
            [("course_id", 1), ("student_user_id", 1), ("updated_at", -1)]
        )
        await self._collection.create_index([("course_id", 1), ("challenge_id", 1)])

    async def append_interaction(
        self,
        *,
        session_id: str,
        course_id: UUID,
        challenge_id: UUID,
        student_user_id: UUID,
        risk_level: str,
        challenge_subtype: str,
        user_message: str,
        assistant_message: str,
        model_id: str,
        provider: str,
        model_version: str,
        fallback_used: bool,
        leak_blocked: bool,
        similarity_pct: float,
        jailbreak_flagged: bool,
        latency_ms: int,
        correlation_id: str,
        submission_id: UUID | None = None,
    ) -> dict[str, Any]:
        now = datetime.now(timezone.utc)
        user_entry = {
            "role": "user",
            "content": user_message,
            "timestamp": now.isoformat(),
            "jailbreak_flagged": jailbreak_flagged,
            "correlation_id": correlation_id,
        }
        assistant_entry = {
            "role": "assistant",
            "content": assistant_message,
            "timestamp": now.isoformat(),
            "model_id": model_id,
            "provider": provider,
            "model_version": model_version,
            "fallback_used": fallback_used,
            "leak_blocked": leak_blocked,
            "similarity_pct": round(similarity_pct, 2),
            "jailbreak_flagged": jailbreak_flagged,
            "latency_ms": latency_ms,
            "correlation_id": correlation_id,
        }

        set_fields: dict[str, Any] = {
            "course_id": str(course_id),
            "challenge_id": str(challenge_id),
            "student_user_id": str(student_user_id),
            "risk_level": risk_level,
            "challenge_subtype": challenge_subtype,
            "updated_at": now,
        }
        if submission_id is not None:
            set_fields["submission_id"] = str(submission_id)

        await self._collection.update_one(
            {"session_id": session_id},
            {
                "$setOnInsert": {
                    "session_id": session_id,
                    "created_at": now,
                    "tutor_unavailable_events": [],
                },
                "$set": set_fields,
                "$push": {"messages": {"$each": [user_entry, assistant_entry]}},
            },
            upsert=True,
        )
        return await self.get_session(session_id) or {}

    async def record_tutor_unavailable(
        self,
        *,
        session_id: str,
        course_id: UUID,
        challenge_id: UUID,
        student_user_id: UUID,
        reason: str,
        correlation_id: str,
    ) -> None:
        now = datetime.now(timezone.utc)
        await self._collection.update_one(
            {"session_id": session_id},
            {
                "$setOnInsert": {
                    "session_id": session_id,
                    "created_at": now,
                    "messages": [],
                    "risk_level": "MEDIUM",
                    "challenge_subtype": "UNKNOWN",
                },
                "$set": {
                    "course_id": str(course_id),
                    "challenge_id": str(challenge_id),
                    "student_user_id": str(student_user_id),
                    "tutor_unavailable": True,
                    "updated_at": now,
                },
                "$push": {
                    "tutor_unavailable_events": {
                        "timestamp": now.isoformat(),
                        "reason": reason,
                        "correlation_id": correlation_id,
                    }
                },
            },
            upsert=True,
        )

    async def get_session(self, session_id: str) -> dict[str, Any] | None:
        doc = await self._collection.find_one({"session_id": session_id}, {"_id": 0})
        return self._serialize(doc) if doc else None

    async def list_by_course(
        self,
        course_id: UUID,
        *,
        student_user_id: UUID | None = None,
        challenge_id: UUID | None = None,
        limit: int = 50,
    ) -> list[dict[str, Any]]:
        query: dict[str, Any] = {"course_id": str(course_id)}
        if student_user_id is not None:
            query["student_user_id"] = str(student_user_id)
        if challenge_id is not None:
            query["challenge_id"] = str(challenge_id)

        cursor = self._collection.find(query, {"_id": 0}).sort("updated_at", -1).limit(limit)
        docs = await cursor.to_list(length=limit)
        return [self._serialize(doc) for doc in docs]

    async def anonymize_course_transcripts(self, course_id: UUID, anon_tag: str) -> int:
        res = await self._collection.update_many(
            {"course_id": str(course_id)},
            {
                "$set": {
                    "student_user_id": anon_tag,
                    "anonymized": True,
                    "updated_at": datetime.now(timezone.utc),
                }
            },
        )
        return int(getattr(res, "modified_count", 0))

    @staticmethod
    def _serialize(doc: dict[str, Any]) -> dict[str, Any]:
        out = dict(doc)
        for key in ("created_at", "updated_at"):
            val = out.get(key)
            if isinstance(val, datetime):
                out[key] = val.isoformat()
        return out
