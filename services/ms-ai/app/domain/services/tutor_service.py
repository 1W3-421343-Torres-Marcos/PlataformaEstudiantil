from datetime import datetime, timezone
from uuid import UUID, uuid4

from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.domain.services.anti_leak_filter import AntiLeakFilter
from app.domain.services.jailbreak_detector import SILENT_NEUTRAL_REPLY, detect_jailbreak
from app.domain.services.model_config_service import ModelConfigService
from app.domain.services.risk_classifier import build_tutor_system_prompt, classify_risk
from app.domain.services.topic_scope_guard import evaluate_topic_scope
from app.infrastructure.database import AiSecurityIncident, ChallengeAiReference
from app.infrastructure.llm_gateway import LlmGateway, LlmMessage, LlmUnavailableError
from app.infrastructure.mongo_transcripts import MongoTranscriptRepository
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient

SAFE_SOCRATIC_FALLBACK = (
    "Analicemos la estructura de tu algoritmo sin escribir el codigo completo: "
    "que invariante deberia mantenerse en cada iteracion y que condicion marca el caso base?"
)


class TutorChatRequest(BaseModel):
    course_id: UUID
    challenge_id: UUID
    session_id: str | None = Field(default=None, max_length=128)
    challenge_title: str = Field(default="Desafio", min_length=1, max_length=200)
    challenge_statement: str = Field(default="", max_length=4000)
    challenge_subtype: str = Field(default="ALGORITHMS", max_length=32)
    language: str = Field(default="python", max_length=32)
    student_code: str | None = Field(default=None, max_length=16000)
    student_message: str = Field(min_length=1, max_length=4000)


class TutorService:
    def __init__(self) -> None:
        self._model_service = ModelConfigService()
        self._anti_leak = AntiLeakFilter()

    async def chat(
        self,
        session: AsyncSession,
        req: TutorChatRequest,
        actor: AuthenticatedUser,
        *,
        redis_client: RedisParameterAndRateLimitClient,
        transcript_repo: MongoTranscriptRepository,
        llm_gateway: LlmGateway,
        event_publisher: RabbitMqEventPublisher | None,
    ) -> dict:
        await redis_client.check_rate_limit(actor.user_id, scope="tutor")

        session_id = (req.session_id or "").strip() or f"{req.course_id}:{req.challenge_id}:{actor.user_id}"
        risk_level = classify_risk(req.challenge_subtype)

        existing_session = await transcript_repo.get_session(session_id)
        prior_turns = len(existing_session.get("messages", [])) // 2 if existing_session else 0
        hint_level = min(3, prior_turns + 1)

        reference = await session.get(ChallengeAiReference, req.challenge_id)
        ref_solution = reference.reference_solution if reference else None
        ref_language = reference.language if reference else req.language
        topic_keywords = list(reference.topic_keywords or []) if reference else []

        now = datetime.now(timezone.utc)

        jb = detect_jailbreak(req.student_message)
        if jb.detected:
            incident = AiSecurityIncident(
                id=uuid4(),
                course_id=req.course_id,
                challenge_id=req.challenge_id,
                student_user_id=actor.user_id,
                session_id=session_id,
                incident_type="JAILBREAK_ATTEMPT",
                severity=jb.severity,
                excerpt_redacted=jb.excerpt_redacted,
                created_at=now,
            )
            session.add(incident)
            await session.commit()

            if event_publisher is not None:
                await event_publisher.publish_jailbreak_detected(
                    incident_id=incident.id,
                    course_id=req.course_id,
                    challenge_id=req.challenge_id,
                    student_user_id=actor.user_id,
                    session_id=session_id,
                    severity=jb.severity,
                    detected_at=now,
                    correlation_id=actor.correlation_id,
                )

            await transcript_repo.append_interaction(
                session_id=session_id,
                course_id=req.course_id,
                challenge_id=req.challenge_id,
                student_user_id=actor.user_id,
                risk_level=risk_level,
                challenge_subtype=req.challenge_subtype.upper(),
                user_message=req.student_message,
                assistant_message=SILENT_NEUTRAL_REPLY,
                model_id="guardrail/silent",
                provider="internal",
                model_version="1.0",
                fallback_used=False,
                leak_blocked=False,
                similarity_pct=0.0,
                jailbreak_flagged=True,
                latency_ms=1,
                correlation_id=actor.correlation_id,
            )
            return {
                "sessionId": session_id,
                "reply": SILENT_NEUTRAL_REPLY,
                "riskLevel": risk_level,
                "hintLevel": hint_level,
                "tutorAvailable": True,
                "modelUsed": "guardrail/socratic",
                "regeneratedByAntiLeak": False,
                "offTopicRedirected": False,
                "createdAt": now.isoformat(),
            }

        scope = evaluate_topic_scope(
            student_message=req.student_message,
            challenge_title=req.challenge_title,
            challenge_statement=req.challenge_statement,
            topic_keywords=topic_keywords,
        )
        if not scope.in_scope and scope.redirect_reply:
            await transcript_repo.append_interaction(
                session_id=session_id,
                course_id=req.course_id,
                challenge_id=req.challenge_id,
                student_user_id=actor.user_id,
                risk_level=risk_level,
                challenge_subtype=req.challenge_subtype.upper(),
                user_message=req.student_message,
                assistant_message=scope.redirect_reply,
                model_id="guardrail/topic-scope",
                provider="internal",
                model_version="1.0",
                fallback_used=False,
                leak_blocked=False,
                similarity_pct=0.0,
                jailbreak_flagged=False,
                latency_ms=1,
                correlation_id=actor.correlation_id,
            )
            return {
                "sessionId": session_id,
                "reply": scope.redirect_reply,
                "riskLevel": risk_level,
                "hintLevel": hint_level,
                "tutorAvailable": True,
                "modelUsed": "guardrail/topic-scope",
                "regeneratedByAntiLeak": False,
                "offTopicRedirected": True,
                "createdAt": now.isoformat(),
            }

        assignment = await self._model_service.get_assignment(session, "TUTOR")
        par11_threshold = await redis_client.get_par11_anti_leak_threshold()

        user_prompt = req.student_message
        if req.student_code:
            user_prompt = f"{req.student_message}\n\n[Codigo actual del alumno]:\n{req.student_code[:3000]}"

        regenerated = False
        leak_blocked = False
        similarity_pct = 0.0
        max_blocked_similarity_pct = 0.0
        final_reply = ""
        model_used = assignment.primary_model
        provider_used = assignment.provider
        model_version = assignment.model_version
        fallback_used = False
        latency_ms = 1

        try:
            for attempt in range(3):
                system_prompt = build_tutor_system_prompt(
                    risk_level=risk_level,
                    challenge_title=req.challenge_title,
                    challenge_statement=req.challenge_statement,
                    hint_level=hint_level,
                    restrictive_regeneration=(attempt > 0),
                )
                llm_resp = await llm_gateway.complete(
                    function_name="TUTOR",
                    primary_model=assignment.primary_model,
                    provider=assignment.provider,
                    model_version=assignment.model_version,
                    fallback_models=list(assignment.fallback_models or []),
                    messages=[
                        LlmMessage(role="system", content=system_prompt),
                        LlmMessage(role="user", content=user_prompt),
                    ],
                    temperature=assignment.temperature,
                    max_tokens=assignment.max_tokens,
                )
                model_used = llm_resp.model_id
                provider_used = llm_resp.provider
                model_version = llm_resp.model_version
                fallback_used = llm_resp.fallback_used
                latency_ms = llm_resp.latency_ms

                eval_res = self._anti_leak.evaluate(
                    candidate_reply=llm_resp.content,
                    reference_solution=ref_solution,
                    language=ref_language,
                    risk_level=risk_level,
                    par11_threshold=par11_threshold,
                )
                similarity_pct = eval_res.similarity_pct
                if not eval_res.leak_detected:
                    final_reply = llm_resp.content
                    regenerated = attempt > 0
                    break

                leak_blocked = True
                max_blocked_similarity_pct = max(max_blocked_similarity_pct, eval_res.similarity_pct)
                regenerated = True
            else:
                final_reply = SAFE_SOCRATIC_FALLBACK
                similarity_pct = max_blocked_similarity_pct
        except LlmUnavailableError as exc:
            await transcript_repo.record_tutor_unavailable(
                session_id=session_id,
                course_id=req.course_id,
                challenge_id=req.challenge_id,
                student_user_id=actor.user_id,
                reason=str(exc),
                correlation_id=actor.correlation_id,
            )
            degraded_msg = (
                "El Tutor de IA no esta disponible temporalmente. Podes continuar resolviendo y enviar "
                "tu entrega sin penalizacion (score IA neutro)."
            )
            return {
                "sessionId": session_id,
                "reply": degraded_msg,
                "riskLevel": risk_level,
                "hintLevel": hint_level,
                "tutorAvailable": False,
                "modelUsed": None,
                "regeneratedByAntiLeak": False,
                "offTopicRedirected": False,
                "createdAt": now.isoformat(),
            }

        await transcript_repo.append_interaction(
            session_id=session_id,
            course_id=req.course_id,
            challenge_id=req.challenge_id,
            student_user_id=actor.user_id,
            risk_level=risk_level,
            challenge_subtype=req.challenge_subtype.upper(),
            user_message=req.student_message,
            assistant_message=final_reply,
            model_id=model_used,
            provider=provider_used,
            model_version=model_version,
            fallback_used=fallback_used,
            leak_blocked=leak_blocked,
            similarity_pct=max(similarity_pct, max_blocked_similarity_pct) if leak_blocked else similarity_pct,
            jailbreak_flagged=False,
            latency_ms=latency_ms,
            correlation_id=actor.correlation_id,
        )

        return {
            "sessionId": session_id,
            "reply": final_reply,
            "riskLevel": risk_level,
            "hintLevel": hint_level,
            "tutorAvailable": True,
            "modelUsed": model_used,
            "regeneratedByAntiLeak": regenerated,
            "offTopicRedirected": False,
            "createdAt": now.isoformat(),
        }

    async def list_incidents(
        self, session: AsyncSession, course_id: UUID, actor: AuthenticatedUser
    ) -> list[dict]:
        self._require_staff(actor)
        rows = (
            await session.scalars(
                select(AiSecurityIncident)
                .where(AiSecurityIncident.course_id == course_id)
                .order_by(AiSecurityIncident.created_at.desc())
            )
        ).all()
        return [self._serialize_incident(r) for r in rows]

    async def acknowledge_incident(
        self,
        session: AsyncSession,
        course_id: UUID,
        incident_id: UUID,
        actor: AuthenticatedUser,
    ) -> dict:
        self._require_staff(actor)
        row = await session.get(AiSecurityIncident, incident_id)
        if row is None or row.course_id != course_id:
            raise DomainError(404, "INCIDENT_NOT_FOUND", "Incidente de seguridad no encontrado.")
        row.reviewed_by = actor.user_id
        row.reviewed_at = datetime.now(timezone.utc)
        await session.commit()
        return self._serialize_incident(row)

    @staticmethod
    def _require_staff(actor: AuthenticatedUser) -> None:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(
                403,
                "INCIDENTS_ACCESS_FORBIDDEN",
                "Los incidentes de seguridad IA son visibles solo para PROFESOR o ADMIN.",
            )

    @staticmethod
    def _serialize_incident(row: AiSecurityIncident) -> dict:
        return {
            "id": str(row.id),
            "courseId": str(row.course_id),
            "challengeId": str(row.challenge_id),
            "studentUserId": str(row.student_user_id),
            "sessionId": row.session_id,
            "incidentType": row.incident_type,
            "severity": row.severity,
            "excerptRedacted": row.excerpt_redacted,
            "reviewedBy": str(row.reviewed_by) if row.reviewed_by else None,
            "reviewedAt": row.reviewed_at.isoformat() if row.reviewed_at else None,
            "createdAt": row.created_at.isoformat(),
        }
