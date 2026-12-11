from uuid import UUID

from fastapi import APIRouter, Request

from app.core.errors import DomainError
from app.core.security import Role, get_current_user
from app.domain.services.evaluator_service import EvaluateSubmissionRequest, EvaluatorService

router = APIRouter(prefix="/api/v1/ai", tags=["Evaluations"])
_evaluator_service = EvaluatorService()


@router.get("/internal/courses/{course_id}/deferred-scores/pending")
async def get_internal_deferred_scores_pending(course_id: UUID, request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        return await _evaluator_service.get_pending_deferred_summary(session, course_id)


@router.get("/internal/courses/{course_id}/pending-evaluations")
async def get_internal_pending_evaluations_alias(course_id: UUID, request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        return await _evaluator_service.get_pending_deferred_summary(session, course_id)


@router.get("/rubrics/active")
async def get_active_rubric(request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        return await _evaluator_service.get_active_rubric(session)


@router.post("/evaluations/evaluate")
async def evaluate_submission_on_demand(
    body: EvaluateSubmissionRequest, request: Request
) -> dict:
    actor = get_current_user(request)
    if actor.role not in (Role.ADMIN, Role.PROFESOR):
        raise DomainError(
            403,
            "EVALUATION_TRIGGER_FORBIDDEN",
            "Solo PROFESOR o ADMIN pueden disparar evaluaciones manuales.",
        )
    async with request.app.state.session_factory() as session:
        return await _evaluator_service.evaluate_submission(
            session,
            submission_id=body.submission_id,
            course_id=body.course_id,
            challenge_id=body.challenge_id,
            student_user_id=body.student_user_id,
            session_id=body.session_id,
            redis_client=request.app.state.redis_client,
            transcript_repo=request.app.state.transcript_repo,
            llm_gateway=request.app.state.llm_gateway,
            event_publisher=getattr(request.app.state, "event_publisher", None),
            correlation_id=actor.correlation_id,
        )


@router.get("/courses/{course_id}/evaluations/submission/{submission_id}")
async def get_evaluation_by_submission(
    course_id: UUID, submission_id: UUID, request: Request
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _evaluator_service.get_by_submission(
            session, course_id, submission_id, actor
        )


@router.get("/courses/{course_id}/evaluations/mine")
async def list_my_course_evaluations(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        items = await _evaluator_service.list_by_course(
            session, course_id, actor, mine_only=True
        )
    return {"items": items}


@router.get("/courses/{course_id}/evaluations/pending")
async def list_course_pending_evaluations(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    if actor.role not in (Role.ADMIN, Role.PROFESOR):
        raise DomainError(
            403,
            "PENDING_EVALUATIONS_FORBIDDEN",
            "Solo PROFESOR o ADMIN pueden consultar evaluaciones diferidas.",
        )
    async with request.app.state.session_factory() as session:
        items = await _evaluator_service.list_pending_evaluations(session, course_id=course_id)
    return {"items": items}


@router.get("/admin/evaluations/pending")
async def list_all_pending_evaluations(request: Request) -> dict:
    actor = get_current_user(request)
    if actor.role != Role.ADMIN:
        raise DomainError(
            403,
            "ADMIN_REQUIRED",
            "Solo ADMIN puede listar la bandeja global de evaluaciones diferidas/DLQ.",
        )
    async with request.app.state.session_factory() as session:
        items = await _evaluator_service.list_pending_evaluations(session, course_id=None)
    return {"items": items}


@router.post("/admin/evaluations/{evaluation_id}/retry")
async def retry_deferred_evaluation(evaluation_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    if actor.role not in (Role.ADMIN, Role.PROFESOR):
        raise DomainError(
            403,
            "EVALUATION_RETRY_FORBIDDEN",
            "Solo PROFESOR o ADMIN pueden reprocesar evaluaciones diferidas.",
        )
    async with request.app.state.session_factory() as session:
        return await _evaluator_service.retry_deferred_evaluation(
            session,
            evaluation_id=evaluation_id,
            redis_client=request.app.state.redis_client,
            transcript_repo=request.app.state.transcript_repo,
            llm_gateway=request.app.state.llm_gateway,
            event_publisher=getattr(request.app.state, "event_publisher", None),
            correlation_id=actor.correlation_id,
        )


@router.get("/courses/{course_id}/evaluations")
async def list_course_evaluations(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        items = await _evaluator_service.list_by_course(
            session, course_id, actor, mine_only=False
        )
    return {"items": items}
