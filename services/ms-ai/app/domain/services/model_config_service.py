from datetime import datetime, timezone
from uuid import uuid4

from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.infrastructure.database import AiModelAssignment, AiModelAssignmentAudit

AI_FUNCTIONS_ORDER = ("TUTOR", "EVALUATOR", "MODERATOR", "GENERATOR", "RAG")

DEFAULT_MODEL_SEEDS: list[dict] = [
    {
        "function_name": "TUTOR",
        "primary_model": "mock/codepath-tutor-v1",
        "provider": "mock",
        "model_version": "2026.1",
        "fallback_models": ["mock/codepath-tutor-backup-v1"],
        "temperature": 0.3,
        "max_tokens": 1024,
    },
    {
        "function_name": "EVALUATOR",
        "primary_model": "mock/codepath-evaluator-v1",
        "provider": "mock",
        "model_version": "2026.1",
        "fallback_models": [],
        "temperature": 0.0,
        "max_tokens": 1024,
    },
    {
        "function_name": "MODERATOR",
        "primary_model": "mock/codepath-moderator-v1",
        "provider": "mock",
        "model_version": "2026.1",
        "fallback_models": ["mock/codepath-moderator-backup-v1"],
        "temperature": 0.0,
        "max_tokens": 512,
    },
    {
        "function_name": "GENERATOR",
        "primary_model": "mock/codepath-generator-v1",
        "provider": "mock",
        "model_version": "2026.1",
        "fallback_models": ["mock/codepath-generator-backup-v1"],
        "temperature": 0.4,
        "max_tokens": 2048,
    },
    {
        "function_name": "RAG",
        "primary_model": "mock/codepath-rag-v1",
        "provider": "mock",
        "model_version": "2026.1",
        "fallback_models": ["mock/codepath-rag-backup-v1"],
        "temperature": 0.2,
        "max_tokens": 1024,
    },
]


class UpdateModelAssignmentRequest(BaseModel):
    primary_model: str = Field(min_length=1, max_length=128)
    provider: str = Field(min_length=1, max_length=64)
    model_version: str = Field(min_length=1, max_length=64)
    fallback_models: list[str] = Field(default_factory=list)
    temperature: float = Field(default=0.2, ge=0.0, le=2.0)
    max_tokens: int = Field(default=1024, ge=64, le=16384)
    active: bool = True
    reason: str = Field(min_length=3, max_length=500)


class ModelConfigService:
    async def ensure_default_assignments(self, session: AsyncSession) -> None:
        existing = set((await session.scalars(select(AiModelAssignment.function_name))).all())
        now = datetime.now(timezone.utc)
        added = False
        for seed in DEFAULT_MODEL_SEEDS:
            if seed["function_name"] not in existing:
                session.add(
                    AiModelAssignment(
                        function_name=seed["function_name"],
                        primary_model=seed["primary_model"],
                        provider=seed["provider"],
                        model_version=seed["model_version"],
                        fallback_models=list(seed["fallback_models"]),
                        temperature=seed["temperature"],
                        max_tokens=seed["max_tokens"],
                        active=True,
                        updated_by=None,
                        updated_at=now,
                    )
                )
                added = True
        if added:
            await session.commit()

    async def list_assignments(self, session: AsyncSession) -> list[dict]:
        rows = (await session.scalars(select(AiModelAssignment))).all()
        by_fn = {row.function_name: row for row in rows}
        return [
            self._serialize_assignment(by_fn[fn])
            for fn in AI_FUNCTIONS_ORDER
            if fn in by_fn
        ]

    async def get_assignment(self, session: AsyncSession, function_name: str) -> AiModelAssignment:
        fn_upper = function_name.strip().upper()
        if fn_upper not in AI_FUNCTIONS_ORDER:
            raise DomainError(
                400,
                "INVALID_AI_FUNCTION",
                f"Funcion de IA invalida: {function_name}. Permitidas: {', '.join(AI_FUNCTIONS_ORDER)}.",
            )
        row = await session.get(AiModelAssignment, fn_upper)
        if row is None:
            await self.ensure_default_assignments(session)
            row = await session.get(AiModelAssignment, fn_upper)
        if row is None:
            raise DomainError(404, "AI_FUNCTION_NOT_FOUND", f"No existe configuracion para {fn_upper}.")
        return row

    async def update_assignment(
        self,
        session: AsyncSession,
        function_name: str,
        req: UpdateModelAssignmentRequest,
        actor: AuthenticatedUser,
    ) -> dict:
        if actor.role != Role.ADMIN:
            raise DomainError(403, "ADMIN_ROLE_REQUIRED", "Solo ADMIN puede configurar modelos de IA.")

        fn_upper = function_name.strip().upper()
        if fn_upper not in AI_FUNCTIONS_ORDER:
            raise DomainError(
                400,
                "INVALID_AI_FUNCTION",
                f"Funcion de IA invalida: {function_name}.",
            )

        clean_fallbacks = [m.strip() for m in req.fallback_models if m and m.strip()]
        if fn_upper == "EVALUATOR" and clean_fallbacks:
            raise DomainError(
                400,
                "EVALUATOR_SINGLE_MODEL_ONLY",
                "El Evaluador admite estrictamente un unico modelo activo sin fallbacks.",
            )

        clean_reason = req.reason.strip()
        if len(clean_reason) < 3:
            raise DomainError(
                400,
                "AUDIT_REASON_REQUIRED",
                "Debe indicar un motivo valido para auditar el cambio de modelo.",
            )

        row = await self.get_assignment(session, fn_upper)
        previous_snapshot = self._serialize_assignment(row)

        now = datetime.now(timezone.utc)
        row.primary_model = req.primary_model.strip()
        row.provider = req.provider.strip()
        row.model_version = req.model_version.strip()
        row.fallback_models = clean_fallbacks
        row.temperature = req.temperature
        row.max_tokens = req.max_tokens
        row.active = req.active
        row.updated_by = actor.user_id
        row.updated_at = now

        new_snapshot = self._serialize_assignment(row)
        session.add(
            AiModelAssignmentAudit(
                id=uuid4(),
                function_name=fn_upper,
                previous_config=previous_snapshot,
                new_config=new_snapshot,
                reason=clean_reason,
                changed_by=actor.user_id,
                correlation_id=actor.correlation_id,
                created_at=now,
            )
        )
        await session.commit()
        return new_snapshot

    async def list_audit(
        self,
        session: AsyncSession,
        *,
        function_name: str | None = None,
        limit: int = 50,
    ) -> list[dict]:
        stmt = select(AiModelAssignmentAudit).order_by(AiModelAssignmentAudit.created_at.desc()).limit(limit)
        if function_name:
            fn_upper = function_name.strip().upper()
            if fn_upper not in AI_FUNCTIONS_ORDER:
                raise DomainError(400, "INVALID_AI_FUNCTION", f"Funcion de IA invalida: {function_name}.")
            stmt = (
                select(AiModelAssignmentAudit)
                .where(AiModelAssignmentAudit.function_name == fn_upper)
                .order_by(AiModelAssignmentAudit.created_at.desc())
                .limit(limit)
            )

        rows = (await session.scalars(stmt)).all()
        return [
            {
                "id": str(row.id),
                "functionName": row.function_name,
                "previousConfig": row.previous_config,
                "newConfig": row.new_config,
                "reason": row.reason,
                "changedBy": str(row.changed_by),
                "correlationId": row.correlation_id,
                "createdAt": row.created_at.isoformat(),
            }
            for row in rows
        ]

    @staticmethod
    def _serialize_assignment(row: AiModelAssignment) -> dict:
        return {
            "functionName": row.function_name,
            "primaryModel": row.primary_model,
            "provider": row.provider,
            "modelVersion": row.model_version,
            "fallbackModels": list(row.fallback_models or []),
            "temperature": row.temperature,
            "maxTokens": row.max_tokens,
            "active": row.active,
            "updatedBy": str(row.updated_by) if row.updated_by else None,
            "updatedAt": row.updated_at.isoformat(),
        }
